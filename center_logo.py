from PIL import Image
import os

img_path = r"C:\Users\stupi\.gemini\antigravity\brain\2f41191c-75bb-4d16-a26b-a5986b69c543\media__1783186697333.jpg"
out_dir = r"C:\Users\stupi\.gemini\antigravity\scratch\FrostedWidgets\app\src\main\res\mipmap-xxxhdpi"
out_path = os.path.join(out_dir, "ic_launcher_foreground.png")
legacy_out_path = os.path.join(out_dir, "ic_launcher.png")
legacy_round_out_path = os.path.join(out_dir, "ic_launcher_round.png")

os.makedirs(out_dir, exist_ok=True)

img = Image.open(img_path).convert("RGB")

gray = img.convert("L")
threshold = 20
bbox = gray.point(lambda p: 255 if p > threshold else 0).getbbox()

if bbox:
    cropped = img.crop(bbox)
else:
    cropped = img

size = 432
canvas = Image.new("RGB", (size, size), (0, 0, 0))

logo_max_size = 250
logo_w, logo_h = cropped.size
ratio = min(logo_max_size / logo_w, logo_max_size / logo_h)
new_w, new_h = int(logo_w * ratio), int(logo_h * ratio)

resized_logo = cropped.resize((new_w, new_h), Image.Resampling.LANCZOS)

offset_x = (size - new_w) // 2
offset_y = (size - new_h) // 2
canvas.paste(resized_logo, (offset_x, offset_y))

canvas.save(out_path)

# For legacy icons, just scale the canvas down to 192x192
legacy_canvas = canvas.resize((192, 192), Image.Resampling.LANCZOS)
legacy_canvas.save(legacy_out_path)
legacy_canvas.save(legacy_round_out_path)

print("Saved centered icons successfully.")
