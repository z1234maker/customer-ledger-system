from pathlib import Path
import cairosvg

svg = Path("assets/ts-app-icon.svg").read_bytes()
sizes = {"mdpi":48, "hdpi":72, "xhdpi":96, "xxhdpi":144, "xxxhdpi":192}
for density, size in sizes.items():
    out = Path(f"android/app/src/main/res/mipmap-{density}")
    out.mkdir(parents=True, exist_ok=True)
    png = cairosvg.svg2png(bytestring=svg, output_width=size, output_height=size)
    (out / "ic_launcher.png").write_bytes(png)
    (out / "ic_launcher_round.png").write_bytes(png)
# High-resolution source retained as a drawable for future adaptive-icon refinements.
out = Path("android/app/src/main/res/drawable")
out.mkdir(parents=True, exist_ok=True)
(out / "ts_app_icon.png").write_bytes(cairosvg.svg2png(bytestring=svg, output_width=512, output_height=512))
