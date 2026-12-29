#!/usr/bin/env python3
"""Stage pinned Japanese tokenizer and Magpie notice inputs, not model weights.
Magpie source/contract pins reused from the reviewed iOS 1.8 evidence.
No new distribution approval is inferred.
"""
import hashlib
import pathlib
import subprocess
import sys
import urllib.request
import zipfile

root = pathlib.Path(sys.argv[1])
notices = root / "notices"
assert notices.is_dir()
JARS = [
    ("kuromoji-core", "9dec317cab2879474d39bffea4f3f481288d87952c9b5e19d6897b0d5e0d3613"),
    ("kuromoji-ipadic", "24909fd751c0b439f7af5131b080eb65bc85062f0c4977ca4a71c76abe74e0b6"),
]
GIT = [
  [
    "kuromoji-license",
    "atilika/kuromoji",
    "01bdab7f0e031dd2a3b7fb782ccfb0a52bf1fb69",
    "LICENSE.md",
    "445dcb4152366c3fe7241dd3cc2073509c24c23e"
  ],
  [
    "kuromoji-notice",
    "atilika/kuromoji",
    "01bdab7f0e031dd2a3b7fb782ccfb0a52bf1fb69",
    "NOTICE.md",
    "eafa81ce009541bb2f796ba4a4f753f4c2a0c7d4"
  ],
  [
    "kuromoji-contributors",
    "atilika/kuromoji",
    "01bdab7f0e031dd2a3b7fb782ccfb0a52bf1fb69",
    "CONTRIBUTORS.md",
    "5a44ab6d232d90d23624a27e83b54582b55e88ae"
  ],
  [
    "kuromoji-ipadic-notice",
    "atilika/kuromoji",
    "01bdab7f0e031dd2a3b7fb782ccfb0a52bf1fb69",
    "kuromoji-ipadic/NOTICE.md",
    "1b3072c1621a4971e1a15548a8235f08175cbf18"
  ],
  [
    "nemo-speech-license",
    "NVIDIA/NeMo-Speech.cpp",
    "abb0523d8c9cd47737ebf0f6cbe389e5537ff0f8",
    "LICENSE",
    "a98019d81d0919b67368ec33e7c6d1f14462e885"
  ],
  [
    "nemo-speech-notice",
    "NVIDIA/NeMo-Speech.cpp",
    "abb0523d8c9cd47737ebf0f6cbe389e5537ff0f8",
    "NOTICE",
    "15bc9a164ff325d043ceaf470dde5b87a0c204e0"
  ],
  [
    "nemo-speech-third-party-notices",
    "NVIDIA/NeMo-Speech.cpp",
    "abb0523d8c9cd47737ebf0f6cbe389e5537ff0f8",
    "THIRD_PARTY_NOTICES.md",
    "9208b1cc32ed11fa0e9c247f959319d86cdeaff1"
  ],
  [
    "nemo-miniaudio-license",
    "NVIDIA/NeMo-Speech.cpp",
    "abb0523d8c9cd47737ebf0f6cbe389e5537ff0f8",
    "third_party/miniaudio/LICENSE",
    "cdd48787dd152adfc926190c7b8b91d8000a1cc8"
  ],
  [
    "nemo-ggml-llama-license",
    "ggml-org/llama.cpp",
    "bd4f514db14d87fded667787a7a963bfbaa98e89",
    "LICENSE",
    "e7dca554bcb802f98408383a864404e3aa4eacca"
  ],
  [
    "sentencepiece-license",
    "google/sentencepiece",
    "31646a467d2051eb904e0b45de3a73e91fe1c1e3",
    "LICENSE",
    "d645695673349e3947e8e5ae42332d0ac3164cd7"
  ],
  [
    "sentencepiece-absl-license",
    "google/sentencepiece",
    "31646a467d2051eb904e0b45de3a73e91fe1c1e3",
    "third_party/absl/LICENSE",
    "fef7d967815b508d2be5bfe3ded6b62ad302e90c"
  ],
  [
    "sentencepiece-protobuf-lite-license",
    "google/sentencepiece",
    "31646a467d2051eb904e0b45de3a73e91fe1c1e3",
    "third_party/protobuf-lite/LICENSE",
    "19b305b00060a774a9180fb916c14b49edb2008f"
  ],
  [
    "sentencepiece-darts-clone-license",
    "google/sentencepiece",
    "31646a467d2051eb904e0b45de3a73e91fe1c1e3",
    "third_party/darts_clone/LICENSE",
    "28203b3b2d937ad240a79425d6ffe15001d2a298"
  ],
  [
    "sentencepiece-esaxx-license",
    "google/sentencepiece",
    "31646a467d2051eb904e0b45de3a73e91fe1c1e3",
    "third_party/esaxx/LICENSE",
    "07394df7c3732d308872d5c64e337c8739e4c017"
  ],
  [
    "nemo-dictionary-source-license",
    "NVIDIA-NeMo/Speech",
    "a6ad2e07411695f6bf8fb17522b8cf55288c36cd",
    "LICENSE",
    "f7657caa7914c73f23aaf46afc1c6872399b0b2e"
  ],
  [
    "cmudict-license",
    "cmusphinx/cmudict",
    "74790861f652b15e4ac49015a90074ad62a27690",
    "LICENSE",
    "81a0ae8ec00962d2ccce9f93c1dcb17d3cb57abb"
  ],
  [
    "cmudict-attribution",
    "cmusphinx/cmudict",
    "74790861f652b15e4ac49015a90074ad62a27690",
    "README",
    "ea3110304364dd43905fc3c5fb6d94bbb3544d6c"
  ]
]
CARDS = [
  [
    "magpie-tts-model-card",
    "https://huggingface.co/nvidia/magpie_tts_multilingual_357m/resolve/19806879b16d3f2ccf28fb112b1bcd16a3c7923e/README.md",
    31738,
    "a819e61bcc4b1f39372e0085b7b90ef128eb8eb764cca2dc39f63895384eb1fa"
  ],
  [
    "magpie-codec-model-card",
    "https://huggingface.co/nvidia/nemo-nano-codec-22khz-1.89kbps-21.5fps/resolve/fc00890b604aa2de298d2641ffc6c5f6caf8c4d7/README.md",
    13074,
    "80c494428488c0c5823b52b0c87efed0f2f48d53087cb27e38b76e4aa8f0608e"
  ]
]
AGREEMENTS = [
  [
    "nvidia-open-model-license-2025",
    "https://www.nvidia.com/content/dam/en-zz/Solutions/license-agreements/enterprise-software/nvidia-open-model-license-agreements-24-10-2025.pdf",
    79005,
    "4d2fb590aa9b30c47f2058bff17291df7fa2aa0c1bd775a20703da9bb267cfab",
    10224,
    "53626f5acb0fabd3d95dbfe3c04f17758e46f2ad6d286f0f18151edca53a1792"
  ],
  [
    "nvidia-open-model-license-2024",
    "https://developer.download.nvidia.com/licenses/nvidia-open-model-license-agreement-june-2024.pdf",
    151612,
    "396d7de220f6b0e6fcfe33836f1b99a9943769b97c56330444f8efe1b441f607",
    8720,
    "4baa161b4651680abab2530d0014345ba95e92d9a57d76b1c142f74a70a77018"
  ],
  [
    "nvidia-trustworthy-ai-terms",
    "https://www.nvidia.com/content/dam/en-zz/Solutions/license-agreements/trustworthy-ai/Trustworthy%20AI%20terms%20published-2024-07-01.pdf",
    179137,
    "18c09faa73a1521d9e68b4e1daff9a8380ced481b061ab6d1e3ffdffb1da91bd",
    975,
    "91be275e18f0f0921cc93ca3a7275804b33641c3932068333506ea005ef67670"
  ]
]

def fetch(url, maximum):
    request = urllib.request.Request(url, headers={"User-Agent": "TifloAcosta-license-evidence/1.0"})
    with urllib.request.urlopen(request, timeout=120) as response:
        if not response.geturl().startswith("https://"):
            raise ValueError("Non-HTTPS redirect")
        data = response.read(maximum + 1)
    if not data or len(data)>maximum:
        raise ValueError("Unexpected data length")
    return data

def verified(url, maximum, sha, exact=False):
    data = fetch(url, maximum)
    if (exact and len(data)!=maximum) or hashlib.sha256(data).hexdigest()!=sha:
        raise ValueError("Pinned SHA-256 mismatch: "+url)
    return data

for module,sha in JARS:
    url=f"https://repo.maven.apache.org/maven2/com/atilika/kuromoji/{module}/0.9.0/{module}-0.9.0.jar"
    (root/(module+".jar")).write_bytes(verified(url,15000000,sha))

# Check actual published dictionary resources, not just Java class presence.
with zipfile.ZipFile(root/"kuromoji-ipadic.jar") as z:
    dictionary = [x for x in z.infolist() if x.filename.startswith("com/atilika/kuromoji/ipadic/") and not x.filename.endswith(".class") and not x.is_dir()]
    if not dictionary or sum(x.file_size for x in dictionary)<1000000:
        raise ValueError("IPADIC dictionary resources absent")
    print("Pinned Japanese dictionary resource entries:",len(dictionary))

for name,repo,rev,path,sha in GIT:
    data=fetch(f"https://raw.githubusercontent.com/{repo}/{rev}/{path}",1000000)
    if hashlib.sha1(b"blob "+str(len(data)).encode()+b"\0"+data).hexdigest()!=sha:
        raise ValueError("Pinned Git notice mismatch: "+name)
    (notices/(name+".txt")).write_bytes(data)

for name,url,size,sha in CARDS:
    (notices/(name+".txt")).write_bytes(verified(url,size,sha,True))

for name,url,pdf_size,pdf_sha,text_size,text_sha in AGREEMENTS:
    pdf=notices/(name+".pdf")
    text=notices/(name+".txt")
    pdf.write_bytes(verified(url,pdf_size,pdf_sha,True))
    subprocess.run(["pdftotext","-enc","UTF-8",str(pdf),str(text)],check=True)
    data=text.read_bytes()
    if len(data)!=text_size or hashlib.sha256(data).hexdigest()!=text_sha:
        raise ValueError("Agreement extraction differs from reviewed exact text: "+name)
(notices/"nvidia-model-notice.txt").write_bytes(b"Licensed by NVIDIA Corporation under the NVIDIA Open Model License\n")
print("Japanese tokenizer, IPADIC notice and Magpie license/model agreement provenance verified. No weights or distribution approval.")
