# Quake III Arena geometry in the combined review

For the original Windows Steam 2200 profile, the combined Direct Proton plan uses the
existing generated baseq3/q3config.cfg. It recognizes a unique archived pair from
the game's Geometric Detail menu. Missing, duplicate, malformed or custom pairs
stay untouched. Other supported settings can still appear in the review.

| Goal | r_lodbias | r_subdivisions | Direct Proton |
| --- | ---: | ---: | --- |
| Performance | 1 | 20 | 1080p to 720p |
| Balanced | 1 | 12 | 1080p to 720p with matching 16:9 custom window |
| Quality | 0 | 4 | 720p to 1080p |

The review shows both raw values when the preset changes. The combined journal
keeps the original config bytes and launcher size across later changes. Approval
rechecks both stores while stopped. A failed second write triggers compensation.
If the game rewrites the config, stale restore is blocked to preserve newer edits.

## Source evidence

- [Original menu presets](https://github.com/id-Software/Quake-III-Arena/blob/dbe4ddb10315479fc00086f08e25d968b4b43c49/code/q3_ui/ui_video.c)
- [Archived cvars and latched subdivision setting](https://github.com/id-Software/Quake-III-Arena/blob/dbe4ddb10315479fc00086f08e25d968b4b43c49/code/renderer/tr_init.c)
- [Model level selection](https://github.com/id-Software/Quake-III-Arena/blob/dbe4ddb10315479fc00086f08e25d968b4b43c49/code/renderer/tr_mesh.c)
- [Curve subdivision threshold](https://github.com/id-Software/Quake-III-Arena/blob/dbe4ddb10315479fc00086f08e25d968b4b43c49/code/renderer/tr_curve.c)

A higher bias can select simpler models. A larger threshold can simplify curves.
Results depend on the assets and renderer. Synthetic tests establish file and
profile behavior only. Retail execution and frame rates remain unverified.

## Per-game OpenGL mipmap filtering

The same combined review now shows the game's own `r_textureMode` separately
from launcher resolution. Performance uses bilinear `GL_LINEAR_MIPMAP_NEAREST`
(one mip level), quality uses trilinear `GL_LINEAR_MIPMAP_LINEAR` (blending
between levels). Balanced preserves the current mode. The renderer may override
the choice. No DXVK profile, shared GPU setting or driver is changed.

Only a unique generated seta line with an exact menu value is eligible.
Missing, malformed, duplicate and custom modes stay untouched. Approval
rechecks the full snapshot. Restore uses the same original byte backup and
launcher snapshot as geometry. The review compares saved settings only.

In the [original startup sequence](https://github.com/id-Software/Quake-III-Arena/blob/dbe4ddb10315479fc00086f08e25d968b4b43c49/code/qcommon/common.c#L2391-L2401),
safe mode can skip q3config.cfg, autoexec follows it, and command-line
variables are reapplied. The adapter rejects a local baseq3/autoexec.cfg.
External overrides and safe-mode launches cannot be ruled out by file review.

- [Original menu values](https://github.com/id-Software/Quake-III-Arena/blob/dbe4ddb10315479fc00086f08e25d968b4b43c49/code/q3_ui/ui_video.c#L525-L529)
- [Archived renderer setting](https://github.com/id-Software/Quake-III-Arena/blob/dbe4ddb10315479fc00086f08e25d968b4b43c49/code/renderer/tr_init.c#L930)
- [OpenGL mapping](https://github.com/id-Software/Quake-III-Arena/blob/dbe4ddb10315479fc00086f08e25d968b4b43c49/code/renderer/tr_image.c#L70-L72)
