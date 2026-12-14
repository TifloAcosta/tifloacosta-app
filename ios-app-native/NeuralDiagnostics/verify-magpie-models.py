"""Check the exact NVIDIA stack downloaded by the versioned official runtime."""
import hashlib,json,pathlib,sys
root=pathlib.Path(sys.argv[1])
pins=json.loads(pathlib.Path(__file__).with_name("magpie-model-pins.json").read_text())
resolved={}
def verify(path, size, digest):
    assert path.is_file() and not path.is_symlink() and path.stat().st_size==size, path
    with path.open("rb") as f: assert hashlib.file_digest(f,"sha256").hexdigest()==digest,path
for model in pins["models"]:
    directory=root/model["repo"]/model["revision"]
    for artifact in model["artifacts"]:
        role=artifact["role"]
        if artifact["type"]=="file":
            path=directory/artifact["filename"]
            verify(path,artifact["size"],artifact["sha256"])
        else:
            assert artifact["type"]=="tar-ranges"
            path=directory/artifact["directory"]
            assert path.is_dir() and not path.is_symlink()
            expected={x["name"] for x in artifact["members"]}
            assert {x.name for x in path.iterdir()}==expected
            for member in artifact["members"]:
                verify(path/member["name"],member["size"],member["sha256"])
        resolved[role]=str(path)
        print("MAGPIE_VERIFIED",role,path)
assert set(resolved)=={"tts","codec","tokenizer"}
(root/"verified-paths.json").write_text(json.dumps(resolved))
