#!/usr/bin/env python3
"""Report potentially suitable GGUF models. Never download weights or authorize a catalog."""
import argparse
import json
import re
from urllib.parse import urlencode
from urllib.request import Request, urlopen

MAX_BYTES = 4_000_000_000
BASE = 'https://huggingface.co/api/models'
ID = re.compile(r'[A-Za-z0-9_-]+/[A-Za-z0-9_.-]+')
REV = re.compile(r'[0-9a-f]{40}')
FILE = re.compile(r'[A-Za-z0-9_.-]+\.gguf', re.I)
QUANT = re.compile(r'(?:Q4_K_M|Q5_K_M|Q6_K|Q4_0)\.gguf$', re.I)


def get(url):
    request = Request(url, headers={'Accept': 'application/json', 'User-Agent': 'DroidDeck-model-review'})
    with urlopen(request, timeout=30) as response:
        if not response.geturl().startswith('https://huggingface.co/'):
            raise ValueError('Unexpected redirect')
        raw = response.read(8 * 1024 * 1024 + 1)
        if len(raw) > 8 * 1024 * 1024:
            raise ValueError('Oversized model metadata')
        return json.loads(raw)


def candidates(info):
    name, revision = info.get('id'), info.get('sha')
    if not isinstance(name, str) or not ID.fullmatch(name) or not isinstance(revision, str) or not REV.fullmatch(revision):
        return []
    if info.get('private') or info.get('gated') or info.get('disabled'):
        return []
    license_name = (info.get('cardData') or {}).get('license')
    out = []
    for entry in info.get('siblings') or []:
        path, size = entry.get('rfilename'), entry.get('size')
        sha = (entry.get('lfs') or {}).get('sha256')
        if not isinstance(path, str) or not FILE.fullmatch(path) or not QUANT.search(path):
            continue
        if type(size) is not int or not 100_000_000 <= size <= MAX_BYTES:
            continue
        if not isinstance(sha, str) or not re.fullmatch('[0-9a-f]{64}', sha):
            continue
        out.append(dict(repository=name, revision=revision, file=path, size=size, sha256=sha,
                        license=license_name, url=f'https://huggingface.co/{name}/resolve/{revision}/{path}',
                        status='review-required'))
    return out


def discover(limit=30):
    rows = get(BASE+'?'+urlencode({'filter':'gguf', 'pipeline_tag':'text-generation',
                                  'sort':'lastModified', 'direction':-1, 'limit':limit}))
    result = []
    errors = []
    for row in rows:
        name = row.get('id', row.get('modelId', ''))
        if not isinstance(name, str) or not ID.fullmatch(name):
            continue
        try:
            result.extend(candidates(get(BASE+'/'+name+'?blobs=true')))
        except (OSError, ValueError, TypeError) as exc:
            errors.append({'repository': name, 'error': type(exc).__name__})
    return {'schema':1, 'status':'review-required', 'candidates':result, 'errors':errors}


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--limit', type=int, default=30)
    args = parser.parse_args()
    if not 1 <= args.limit <= 50:
        parser.error('limit must be 1..50')
    print(json.dumps(discover(args.limit), ensure_ascii=False, indent=2))
