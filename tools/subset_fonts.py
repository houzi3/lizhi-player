"""Rebuild the full Noto Serif SC face and the lettering used for artwork."""
import subprocess
import sys
from pathlib import Path

FONTS = Path(__file__).resolve().parents[1] / "app/src/main/res/font"
BRUSH = "南京李志热河山阴路的夏天天空之城唱片架全部 张歌本喜欢听过随机随便听听曲库播放曲目连接音源歌词"

if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit("usage: subset_fonts.py NotoSerifSC[wght].ttf MaShanZheng-Regular.ttf")
    # Pin a single weight, preserving all glyphs and Unicode mappings.
    subprocess.run(["hb-subset", sys.argv[1], "--gids=*", "--unicodes=*", "--layout-features=*",
                    "--variations=wght=500", "--output-file=" + str(FONTS / "serif.ttf")], check=True)
    subprocess.run(["hb-subset", sys.argv[2], "--text=" + BRUSH,
                    "--output-file=" + str(FONTS / "brush.ttf")], check=True)
