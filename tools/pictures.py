from PIL import Image
from pathlib import Path
root = Path(__file__).parent.parent
to = root / 'docs' / 'screens'; to.mkdir(exist_ok=True)
for name in ('chats', 'chat', 'chat-light', 'chat-black', 'look', 'settings', 'call', 'hello'):
    im = Image.open(root / 'shots' / f'{name}.png').convert('RGB')
    im.resize((540, round(im.height * 540 / im.width)), Image.LANCZOS).save(to / f'{name}.webp', quality=88, method=6)
print(sum(f.stat().st_size for f in to.iterdir()) // 1024, 'KB')