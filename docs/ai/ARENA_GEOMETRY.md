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
