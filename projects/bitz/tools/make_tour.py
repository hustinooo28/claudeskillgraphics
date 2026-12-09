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
    im = im.crop((0, 0, w, int(w * 1.6)))  # the top of the screen, phone-ish ratio
    im = im.resize((540, int(540 * 1.6)), Image.LANCZOS)
    im.save(os.path.join(dst, out + '.webp'), 'WEBP', quality=72, method=6)
    print(out, os.path.getsize(os.path.join(dst, out + '.webp')))
