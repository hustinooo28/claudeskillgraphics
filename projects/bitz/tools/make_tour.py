"""Rebuilds the first-launch tour images from the latest screenshots (run after the screenshot tests)."""
import os
from PIL import Image

here = os.path.dirname(os.path.abspath(__file__))
src = os.path.join(here, '..', 'screenshots')
dst = os.path.join(here, '..', 'app', 'src', 'main', 'res', 'drawable-nodpi')
for name, out in [('01-home', 'tour_jar'), ('23-home-check-offs', 'tour_checkoffs'), ('27-safe-to-spend', 'tour_safe'),
                  ('05-payment-plan', 'tour_plan'), ('31-bitzy-everyday-questions', 'tour_bitzy')]:
    im = Image.open(os.path.join(src, name + '.png')).convert('RGB')
    w, h = im.size
    want = int(w * 1.6)  # phone-ish ratio, the same as the frame in the tour
    if h < want:
        # A short screenshot: extend it with its own background colour so the frame is filled, never black.
        bg = im.getpixel((4, h - 4))
        tall = Image.new('RGB', (w, want), bg)
        tall.paste(im, (0, 0))
        im = tall
    im = im.crop((0, 0, w, want))
    # Sharp on high-density screens: 864 px wide (the frame is at most ~300 dp wide at ~2.75x).
    im = im.resize((864, int(864 * 1.6)), Image.LANCZOS)
    im.save(os.path.join(dst, out + '.webp'), 'WEBP', quality=86, method=6)
    print(out, os.path.getsize(os.path.join(dst, out + '.webp')))
