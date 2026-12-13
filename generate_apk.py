#!/usr/bin/env python3
import argparse
import glob
import hashlib
import io
import os
import re
import shutil
import subprocess
import urllib.request
from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.abspath(__file__))


def make_slug(name: str, target: str) -> str:
    s = re.sub(r'[^a-z0-9]+', '', name.lower())
    if not s or not s[0].isalpha():
        h = hashlib.md5((name + target).encode()).hexdigest()[:8]
        s = 'app' + h
    return s[:24]


def parse_hex_color(hex_str: str):
    h = hex_str.strip().lstrip('#')
    if len(h) != 6:
        return (26, 35, 58)
    try:
        return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16))
    except ValueError:
        return (26, 35, 58)


def load_font(size: int):
    for path in [
        '/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf',
        '/usr/share/fonts/truetype/liberation/LiberationSans-Bold.ttf',
        '/usr/share/fonts/truetype/freefont/FreeSansBold.ttf',
    ]:
        if os.path.exists(path):
            return ImageFont.truetype(path, size)
    return ImageFont.load_default()


def make_gradient(w: int, h: int, base_rgb):
    img = Image.new('RGB', (w, h))
    draw = ImageDraw.Draw(img)
    r0, g0, b0 = base_rgb
    r1, g1, b1 = max(0, r0 - 22), max(0, g0 - 22), max(0, b0 - 22)
    for y in range(h):
        t = y / max(1, h - 1)
        c = (
            int(r0 * (1 - t) + r1 * t),
            int(g0 * (1 - t) + g1 * t),
            int(b0 * (1 - t) + b1 * t),
        )
        draw.line([(0, y), (w, y)], fill=c)
    return img


def fetch_icon(url: str):
    if not url:
        return None
    try:
        req = urllib.request.Request(url, headers={'User-Agent': 'Mozilla/5.0'})
        with urllib.request.urlopen(req, timeout=15) as resp:
            return Image.open(io.BytesIO(resp.read())).convert('RGBA')
    except Exception as e:
        print(f'Warning: failed to download icon_url ({e}), falling back to text icon')
        return None


def generate_images(app_name: str, bg_color: str, icon_url: str, res_dir: str):
    os.makedirs(os.path.join(res_dir, 'drawable'), exist_ok=True)
    rgb = parse_hex_color(bg_color)
    ext_icon = fetch_icon(icon_url)

    # 1. Square icon (512x512)
    ico = make_gradient(512, 512, rgb)
    if ext_icon is not None:
        fg = ext_icon.copy()
        fg.thumbnail((360, 360), Image.LANCZOS)
        px = (512 - fg.width) // 2
        py = (512 - fg.height) // 2
        ico.paste(fg, (px, py), fg)
    else:
        draw = ImageDraw.Draw(ico)
        draw.rounded_rectangle([36, 36, 476, 476], radius=72, outline=(255, 255, 255, 80), width=6)
        label = app_name.strip()[:2].upper() if len(app_name.strip()) > 0 else 'TV'
        font = load_font(190)
        bbox = draw.textbbox((0, 0), label, font=font)
        tw, th = bbox[2] - bbox[0], bbox[3] - bbox[1]
        draw.text(((512 - tw) // 2, (512 - th) // 2 - 14), label, fill=(255, 255, 255), font=font)
    ico.save(os.path.join(res_dir, 'drawable', 'ic_launcher.png'), 'PNG', optimize=True)

    # 2. TV Banner (640x360)
    ban = make_gradient(640, 360, rgb)
    draw = ImageDraw.Draw(ban)
    draw.rounded_rectangle([24, 24, 616, 336], radius=32, outline=(255, 255, 255), width=3)
    if ext_icon is not None:
        fg = ext_icon.copy()
        fg.thumbnail((170, 170), Image.LANCZOS)
        ban.paste(fg, (76, (360 - fg.height) // 2), fg)
        font = load_font(54)
        text = app_name.strip()[:16]
        bbox = draw.textbbox((0, 0), text, font=font)
        th = bbox[3] - bbox[1]
        draw.text((280, (360 - th) // 2 - 6), text, fill=(255, 255, 255), font=font)
    else:
        font = load_font(68 if len(app_name) <= 12 else 50)
        text = app_name.strip()[:20]
        bbox = draw.textbbox((0, 0), text, font=font)
        tw, th = bbox[2] - bbox[0], bbox[3] - bbox[1]
        draw.text(((640 - tw) // 2, (360 - th) // 2 - 8), text, fill=(255, 255, 255), font=font)
    ban.save(os.path.join(res_dir, 'drawable', 'tv_banner.png'), 'PNG', optimize=True)


def find_sdk():
    sdk = os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT') or '/opt/android-sdk'
    bts = sorted(glob.glob(os.path.join(sdk, 'build-tools', '*')))
    plats = sorted(glob.glob(os.path.join(sdk, 'platforms', 'android-*')))
    if not bts or not plats:
        raise RuntimeError(f'Android SDK not found under {sdk}')
    return bts[-1], os.path.join(plats[-1], 'android.jar')


def escape_java(s: str) -> str:
    return s.replace('\\', '\\\\').replace('"', '\\"')


def escape_xml(s: str) -> str:
    return s.replace('&', '&amp;').replace('<', '&lt;').replace('>', '&gt;').replace('"', '&quot;')


def main():
    ap = argparse.ArgumentParser(description='Generate a standalone Android TV shortcut APK')
    ap.add_argument('--name', required=True, help='Display name on Google TV')
    ap.add_argument('--type', required=True, choices=['url', 'package'], help='Shortcut type')
    ap.add_argument('--target', required=True, help='Website URL or Android package name')
    ap.add_argument('--slug', default='', help='Optional package suffix')
    ap.add_argument('--icon-url', default='', help='Optional direct URL to PNG/JPG icon')
    ap.add_argument('--color', default='#1a233a', help='Hex background color (e.g. #1a233a)')
    ap.add_argument('--out', default='', help='Output APK path')
    args = ap.parse_args()

    slug = args.slug or make_slug(args.name, args.target)
    pkg = f'com.tvshortcut.{slug}'
    out_apk = args.out or os.path.join(ROOT, 'dist', f'{slug}-tv-shortcut.apk')
    os.makedirs(os.path.dirname(os.path.abspath(out_apk)), exist_ok=True)

    work = os.path.join(ROOT, 'build', slug)
    if os.path.exists(work):
        shutil.rmtree(work)
    pkg_dir = os.path.join(work, 'src', *pkg.split('.'))
    res_dir = os.path.join(work, 'res')
    os.makedirs(pkg_dir, exist_ok=True)
    os.makedirs(os.path.join(work, 'gen'), exist_ok=True)
    os.makedirs(os.path.join(work, 'obj'), exist_ok=True)
    os.makedirs(os.path.join(work, 'dex'), exist_ok=True)

    # Render manifest
    manifest_tmpl = open(os.path.join(ROOT, 'template', 'AndroidManifest.xml.tmpl')).read()
    manifest = (manifest_tmpl
                .replace('__PACKAGE_NAME__', pkg)
                .replace('__APP_NAME__', escape_xml(args.name)))
    manifest_path = os.path.join(work, 'AndroidManifest.xml')
    open(manifest_path, 'w').write(manifest)

    # Render MainActivity.java
    java_tmpl = open(os.path.join(ROOT, 'template', 'MainActivity.java.tmpl')).read()
    java_code = (java_tmpl
                 .replace('__PACKAGE_NAME__', pkg)
                 .replace('__TARGET_TYPE__', escape_java(args.type))
                 .replace('__TARGET_VALUE__', escape_java(args.target)))
    java_path = os.path.join(pkg_dir, 'MainActivity.java')
    open(java_path, 'w').write(java_code)

    # Generate icon & TV banner
    generate_images(args.name, args.color, args.icon_url, res_dir)

    bt, ajar = find_sdk()
    print(f'Building {pkg} ({args.name}) using {bt}')

    subprocess.run([os.path.join(bt, 'aapt2'), 'compile', '--dir', res_dir, '-o', os.path.join(work, 'res.zip')], check=True)
    subprocess.run([
        os.path.join(bt, 'aapt2'), 'link',
        '-o', os.path.join(work, 'unsigned.apk'),
        '-I', ajar,
        '--manifest', manifest_path,
        '--java', os.path.join(work, 'gen'),
        os.path.join(work, 'res.zip'),
        '--auto-add-overlay',
    ], check=True)

    java_files = [java_path] + glob.glob(os.path.join(work, 'gen', '**', '*.java'), recursive=True)
    subprocess.run(['javac', '-source', '11', '-target', '11', '-cp', ajar, '-d', os.path.join(work, 'obj')] + java_files, check=True)

    class_files = glob.glob(os.path.join(work, 'obj', '**', '*.class'), recursive=True)
    subprocess.run([os.path.join(bt, 'd8'), '--lib', ajar, '--min-api', '26', '--output', os.path.join(work, 'dex')] + class_files, check=True)

    subprocess.run(['zip', '-qj', os.path.join(work, 'unsigned.apk'), os.path.join(work, 'dex', 'classes.dex')], check=True)
    subprocess.run([os.path.join(bt, 'zipalign'), '-f', '4', os.path.join(work, 'unsigned.apk'), os.path.join(work, 'aligned.apk')], check=True)

    ks = os.path.join(work, 'release.keystore')
    subprocess.run([
        'keytool', '-genkeypair', '-v', '-keystore', ks,
        '-storepass', 'tvshortcut', '-alias', 'shortcut', '-keypass', 'tvshortcut',
        '-keyalg', 'RSA', '-keysize', '2048', '-validity', '10000',
        '-dname', f'CN={args.name},O=TVShortcut,C=UA',
    ], check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)

    subprocess.run([
        os.path.join(bt, 'apksigner'), 'sign',
        '--ks', ks, '--ks-key-alias', 'shortcut',
        '--ks-pass', 'pass:tvshortcut', '--key-pass', 'pass:tvshortcut',
        '--v1-signing-enabled', 'true', '--v2-signing-enabled', 'true', '--v3-signing-enabled', 'true',
        '--out', out_apk, os.path.join(work, 'aligned.apk'),
    ], check=True)

    print(f'Done! APK ready: {out_apk}')


if __name__ == '__main__':
    main()
