"""Compile the approved HD kingdom logo into GUI, block and item textures."""
from pathlib import Path
from PIL import Image, ImageDraw, ImageOps

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "src/main/resources/assets/medieval_coins"
SOURCE = ROOT / "artwork/heraldry/couture/royal-original.png"

def save(image, path):
    path.parent.mkdir(parents=True, exist_ok=True)
    image.save(path, optimize=True)

def generate_royal_assets():
    with Image.open(SOURCE) as opened:
        logo = opened.convert("RGBA")
    if logo.size != (2048, 2048):
        raise ValueError("The approved kingdom master must be 2048 x 2048.")
    texture = logo.resize((512, 512), Image.Resampling.LANCZOS)
    save(texture, ASSETS / "textures/block/renblood_royal_emblem.png")
    save(texture, ASSETS / "textures/gui/renblood_logo.png")
    save(texture, ROOT / "src/main/resources/renblood_logo.png")
    for kind in ("seal", "pedestal"):
        icon = Image.new("RGBA", (64, 64))
        if kind == "pedestal":
            draw = ImageDraw.Draw(icon)
            draw.rectangle((10, 55, 54, 62), fill="#444e58")
            draw.rectangle((25, 42, 39, 56), fill="#aa8952")
        x, y, x1, y1 = 4, 0, 60, 56 if kind == "pedestal" else 64
        fitted = ImageOps.contain(logo, (x1 - x, y1 - y), Image.Resampling.LANCZOS)
        icon.alpha_composite(fitted, (x + (x1 - x - fitted.width) // 2, y + (y1 - y - fitted.height) // 2))
        save(icon, ASSETS / ("textures/item/renblood_royal_" + kind + ".png"))
    print("Royal assets compiled: 512px GUI/block and 64px item icons.")

if __name__ == "__main__":
    generate_royal_assets()
