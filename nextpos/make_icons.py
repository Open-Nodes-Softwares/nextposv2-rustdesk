"""Make the Windows icon files from flutter/assets/icon.svg (NextPOS Remote Support).

Run on Windows: python nextpos/make_icons.py
Renders the SVG with Microsoft Edge (headless), resizes with Windows' own System.Drawing,
and writes res/icon.ico, res/tray-icon.ico and flutter/windows/runner/resources/app_icon.ico,
each holding PNG images at 16, 24, 32, 48, 64 and 256 pixels. Nothing is installed.
"""
import os
import struct
import subprocess
import sys
import tempfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SVG = os.path.join(ROOT, 'flutter', 'assets', 'icon.svg')
OUTPUTS = ['res/icon.ico', 'res/tray-icon.ico', 'flutter/windows/runner/resources/app_icon.ico']
SIZES = [16, 24, 32, 48, 64, 256]
EDGE = [r'C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe',
        r'C:\Program Files\Microsoft\Edge\Application\msedge.exe']

RESIZE = r'''
param($src, $dst, $size)
Add-Type -AssemblyName System.Drawing
$img = [System.Drawing.Image]::FromFile($src)
$bmp = New-Object System.Drawing.Bitmap $size, $size, ([System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
$g = [System.Drawing.Graphics]::FromImage($bmp)
$g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
$g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::HighQuality
$g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
$g.CompositingQuality = [System.Drawing.Drawing2D.CompositingQuality]::HighQuality
$g.Clear([System.Drawing.Color]::Transparent)
$g.DrawImage($img, 0, 0, $size, $size)
$bmp.Save($dst, [System.Drawing.Imaging.ImageFormat]::Png)
$g.Dispose(); $bmp.Dispose(); $img.Dispose()
'''


def render(tmp):
    edge = next((p for p in EDGE if os.path.isfile(p)), None)
    if not edge:
        sys.exit('Microsoft Edge not found')
    page = os.path.join(tmp, 'icon.html')
    with open(SVG, encoding='utf-8') as f:
        svg = f.read()
    with open(page, 'w', encoding='utf-8') as f:
        f.write('<!DOCTYPE html><html><body style="margin:0;background:transparent">'
                '<div style="width:1024px;height:1024px">' + svg + '</div></body></html>')
    big = os.path.join(tmp, 'icon-1024.png')
    subprocess.run([edge, '--headless=new', '--disable-gpu', '--hide-scrollbars',
                    '--default-background-color=00000000', '--window-size=1024,1024',
                    '--screenshot=' + big, 'file:///' + page.replace('\\', '/')],
                   check=True, capture_output=True, timeout=120)
    if not os.path.isfile(big):
        sys.exit('Edge did not write the image')
    return big


def resize(big, tmp):
    script = os.path.join(tmp, 'resize.ps1')
    with open(script, 'w', encoding='utf-8') as f:
        f.write(RESIZE)
    pngs = []
    for size in SIZES:
        out = os.path.join(tmp, f'icon-{size}.png')
        subprocess.run(['powershell', '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', script,
                        big, out, str(size)], check=True, capture_output=True, timeout=60)
        with open(out, 'rb') as f:
            pngs.append((size, f.read()))
    return pngs


def ico(pngs):
    head = struct.pack('<HHH', 0, 1, len(pngs))
    offset = 6 + 16 * len(pngs)
    entries, data = b'', b''
    for size, png in pngs:
        s = 0 if size >= 256 else size
        entries += struct.pack('<BBBBHHII', s, s, 0, 0, 1, 32, len(png), offset + len(data))
        data += png
    return head + entries + data


def main():
    with tempfile.TemporaryDirectory() as tmp:
        pngs = resize(render(tmp), tmp)
        blob = ico(pngs)
        for rel in OUTPUTS:
            with open(os.path.join(ROOT, rel), 'wb') as f:
                f.write(blob)
        if '--preview' in sys.argv:   # --preview <folder>: also keep the PNGs there, to look at
            folder = sys.argv[sys.argv.index('--preview') + 1]
            for size, png in pngs:
                with open(os.path.join(folder, f'icon-{size}.png'), 'wb') as f:
                    f.write(png)
    print('wrote', ', '.join(OUTPUTS))


if __name__ == '__main__':
    main()
