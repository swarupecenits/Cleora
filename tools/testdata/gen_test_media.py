"""Generates a deterministic test library for CLEORA's emulator tests.

The tree mirrors shared storage (/sdcard). Expected results are printed at the end so the
app's findings can be checked against them.
"""
import os
import random
import shutil
import sys
import time
from datetime import datetime, timedelta

from PIL import Image, ImageDraw, ImageEnhance, ImageFilter

OUT = sys.argv[1]
W, H = 2000, 1500


def scene(seed: int, size=(W, H)) -> Image.Image:
    rnd = random.Random(seed)
    img = Image.new("RGB", size)
    d = ImageDraw.Draw(img)
    top = tuple(rnd.randint(30, 220) for _ in range(3))
    bottom = tuple(rnd.randint(30, 220) for _ in range(3))
    for y in range(size[1]):
        t = y / size[1]
        d.line([(0, y), (size[0], y)], fill=tuple(int(top[i] * (1 - t) + bottom[i] * t) for i in range(3)))
    for _ in range(rnd.randint(10, 18)):
        x0, y0 = rnd.randint(0, size[0]), rnd.randint(0, size[1])
        x1, y1 = x0 + rnd.randint(120, 700), y0 + rnd.randint(120, 600)
        colour = tuple(rnd.randint(0, 255) for _ in range(3))
        if rnd.random() < 0.5:
            d.ellipse([x0, y0, x1, y1], fill=colour)
        else:
            d.rectangle([x0, y0, x1, y1], fill=colour)
    return img.filter(ImageFilter.GaussianBlur(1.2))


def exif_for(when: datetime) -> Image.Exif:
    exif = Image.Exif()
    stamp = when.strftime("%Y:%m:%d %H:%M:%S")
    exif[0x0132] = stamp  # DateTime
    ifd = exif.get_ifd(0x8769)
    ifd[0x9003] = stamp  # DateTimeOriginal
    ifd[0x9004] = stamp  # DateTimeDigitized
    exif[0x010F] = "CLEORA Test"  # Make
    exif[0x0110] = "Synthetic Camera"  # Model
    return exif


def save_jpeg(img: Image.Image, path: str, when: datetime, quality=92):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path, "JPEG", quality=quality, exif=exif_for(when))
    stamp(path, when)


def stamp(path: str, when: datetime):
    t = time.mktime(when.timetuple())
    os.utime(path, (t, t))


def copy(src: str, dst: str):
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    shutil.copy2(src, dst)


def blob(path: str, size: int, header: bytes, when: datetime, seed: int):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    rnd = random.Random(seed)
    with open(path, "wb") as f:
        f.write(header)
        remaining = size - len(header)
        chunk = 1 << 20
        while remaining > 0:
            n = min(chunk, remaining)
            f.write(rnd.randbytes(n))
            remaining -= n
    stamp(path, when)


if os.path.exists(OUT):
    shutil.rmtree(OUT)
os.makedirs(OUT)

now = datetime.now().replace(microsecond=0)
cam = os.path.join(OUT, "DCIM", "Camera")
camera_files = {}

# 8 distinct camera photos (scenes 1..8), spread over the last months.
for i in range(1, 9):
    when = now - timedelta(days=10 * i, hours=i)
    name = f"IMG_{when:%Y%m%d_%H%M%S}.jpg"
    path = os.path.join(cam, name)
    save_jpeg(scene(i), path, when)
    camera_files[i] = path

# Burst: 5 frames of scene 20, 1 second apart, tiny shifts + noise.
base = scene(20)
burst_start = now - timedelta(days=3, hours=2)
for k in range(5):
    when = burst_start + timedelta(seconds=k)
    frame = base.transform(base.size, Image.AFFINE, (1, 0, 3 * k, 0, 1, 2 * k))
    frame = ImageEnhance.Brightness(frame).enhance(1.0 + 0.01 * k)
    save_jpeg(frame, os.path.join(cam, f"IMG_{when:%Y%m%d_%H%M%S}_BURST{k + 1:03d}.jpg"), when)

# Similar edits (NOT byte-identical): brightened + slightly cropped scene 1; recompressed smaller scene 2.
edits = os.path.join(OUT, "Pictures", "Edited")
src1 = Image.open(camera_files[1])
crop = src1.crop((40, 30, W - 40, H - 30)).resize((W, H))
save_jpeg(ImageEnhance.Brightness(crop).enhance(1.08), os.path.join(edits, "IMG_scene1_edit.jpg"), now - timedelta(days=9))
src2 = Image.open(camera_files[2])
save_jpeg(src2.resize((int(W * 0.8), int(H * 0.8))), os.path.join(edits, "IMG_scene2_small.jpg"), now - timedelta(days=19), quality=70)

# Exact duplicates in other folders.
download = os.path.join(OUT, "Download")
copy(camera_files[1], os.path.join(download, os.path.basename(camera_files[1]).replace(".jpg", " (1).jpg")))
copy(camera_files[3], os.path.join(download, "holiday.jpg"))
copy(camera_files[3], os.path.join(OUT, "Pictures", "Backup", "holiday_backup.jpg"))

# Screenshots: 6 old, 2 recent.
shots = os.path.join(OUT, "Pictures", "Screenshots")
for k in range(8):
    when = now - timedelta(days=(90 + 7 * k) if k < 6 else k)
    img = scene(100 + k, size=(1080, 2400))
    d = ImageDraw.Draw(img)
    d.rectangle([0, 0, 1080, 90], fill=(20, 20, 24))
    path = os.path.join(shots, f"Screenshot_{when:%Y%m%d-%H%M%S}.png")
    os.makedirs(shots, exist_ok=True)
    img.save(path, "PNG")
    stamp(path, when)

# One large image (~noise PNG, well above 10 MB).
large = os.path.join(OUT, "Pictures", "Large")
os.makedirs(large, exist_ok=True)
noise = Image.frombytes("RGB", (3000, 2200), random.Random(7).randbytes(3000 * 2200 * 3))
noise_path = os.path.join(large, "panorama_raw.png")
noise.save(noise_path, "PNG")
stamp(noise_path, now - timedelta(days=200))

# WhatsApp (modern location).
wa = os.path.join(OUT, "Android", "media", "com.whatsapp", "WhatsApp", "Media")
copy(camera_files[4], os.path.join(wa, "WhatsApp Images", "IMG-20241105-WA0001.jpg"))  # received duplicate of scene 4
save_jpeg(scene(30), os.path.join(wa, "WhatsApp Images", "IMG-20241106-WA0002.jpg"), now - timedelta(days=40))
save_jpeg(scene(31), os.path.join(wa, "WhatsApp Images", "Sent", "IMG-20241107-WA0003.jpg"), now - timedelta(days=39))
open(os.path.join(wa, "WhatsApp Images", "Sent", ".nomedia"), "w").close()
for k in range(3):
    save_jpeg(scene(40 + k, size=(1080, 1920)), os.path.join(wa, ".Statuses", f"{k:02d}ab{k * 37:04x}cd.jpg"), now - timedelta(hours=5 + k))
blob(os.path.join(wa, "WhatsApp Documents", "Invoice_March.pdf"), 1_800_000, b"%PDF-1.4\n", now - timedelta(days=60), 51)

# Telegram.
tg = os.path.join(OUT, "Android", "media", "org.telegram.messenger", "Telegram", "Telegram Images")
save_jpeg(scene(60), os.path.join(tg, "541234567_121.jpg"), now - timedelta(days=12))

# Non-media files (visible with All files access).
blob(os.path.join(download, "trip_photos_archive.zip"), 62_000_000, b"PK\x03\x04", now - timedelta(days=130), 71)
blob(os.path.join(download, "game_installer.apk"), 31_000_000, b"PK\x03\x04", now - timedelta(days=45), 72)
blob(os.path.join(OUT, "Documents", "Annual_report.pdf"), 3_200_000, b"%PDF-1.7\n", now - timedelta(days=20), 73)
with open(os.path.join(OUT, "Documents", "notes.txt"), "w", encoding="utf-8") as f:
    f.write("CLEORA test notes\n" * 200)

total = sum(os.path.getsize(os.path.join(r, f)) for r, _, fs in os.walk(OUT) for f in fs)
print(f"Generated {sum(len(fs) for _, _, fs in os.walk(OUT))} files, {total / 1e6:.1f} MB in {OUT}")
print("Expected: duplicate groups = 3 (scene1 x2, scene3 x3, scene4 x2); burst group of 5; similar edits for scenes 1 and 2;")
print("          8 screenshots (6 older than 30 days); 1 large image; WhatsApp sent 1, statuses 3; 2 large non-media files.")
