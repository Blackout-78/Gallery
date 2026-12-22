# Third-party notices (Enhance)

Enhance runs two small AI models on the phone with the ncnn library. Nothing is sent anywhere.

| Part | Where from | License |
|---|---|---|
| Models `photo` (realesr-general-x4v3) and `art` (realesr-animevideov3) | Real-ESRGAN by Xintao Wang et al., https://github.com/xinntao/Real-ESRGAN (v0.2.5.0 weights), converted to ncnn files with `tools/convert_model.py` | BSD 3-Clause, Copyright (c) 2021, Xintao Wang |
| ncnn 20261020 (prebuilt Android library, downloaded by the build and checked against a fixed SHA-256) | https://github.com/Tencent/ncnn | BSD 3-Clause, Copyright (C) 2017 THL A29 Limited, a Tencent company |
| Tile approach and model usage reference | https://github.com/xinntao/Real-ESRGAN-ncnn-vulkan | MIT, Copyright (c) 2021 Xintao Wang |

BSD 3-Clause: redistribution and use in source and binary forms, with or without modification, are permitted provided that the copyright notice above, this list of conditions and the following disclaimer are kept; and that the names of the copyright holders and contributors are not used to endorse or promote products derived from this software without specific prior written permission. THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND.

MIT: permission is granted, free of charge, to use, copy, modify and distribute the software, provided the copyright notice is kept. THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND.
