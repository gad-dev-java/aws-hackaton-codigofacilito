import argparse,re
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
def stamp(revision):
    if not re.fullmatch(r"[a-f0-9]{40}",revision):raise ValueError("Expected a full Git revision")
    for module in ("api","worker"):
        target=ROOT/"backend"/module/"target/generated-resources/revision/source-revision.txt"
        target.parent.mkdir(parents=True,exist_ok=True);target.write_text(revision+"\n",encoding="utf-8")
    target=ROOT/"frontend/.generated/source-revision.txt";target.parent.mkdir(parents=True,exist_ok=True)
    target.write_text(revision+"\n",encoding="utf-8")
if __name__=="__main__":
    parser=argparse.ArgumentParser();parser.add_argument("--revision",required=True);stamp(parser.parse_args().revision)
