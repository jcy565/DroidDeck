"""Write the prepared PulseAudio tree as a reproducible tar stream."""
import sys
import tarfile


def bundle_metadata(member):
    member.mtime = 0
    member.uid = member.gid = 0
    member.uname = member.gname = ""
    return member


if __name__ == "__main__":
    with tarfile.open(fileobj=sys.stdout.buffer, mode="w|", format=tarfile.GNU_FORMAT) as archive:
        archive.add(sys.argv[1], arcname=".", filter=bundle_metadata)
