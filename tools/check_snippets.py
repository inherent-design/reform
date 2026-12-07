"""Check source-backed Java excerpts against the actual maintained compilation inputs."""
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[1]
PATTERN = re.compile(r'<!-- snippet: ([^\n]+) -->\s*```java\n([\s\S]*?)```')


def main():
    checked = 0
    errors = []
    for p in sorted((ROOT / 'docs').rglob('*.md')):
        text = p.read_text(encoding="utf-8")
        blocks = list(re.finditer(r'```java\n[\s\S]*?```', text))
        registered = list(PATTERN.finditer(text))
        if len(blocks) != len(registered):
            errors.append(f'{p.relative_to(ROOT)}: Java excerpts need an exact source owner')
        for match in registered:
            source = (ROOT / match.group(1).strip()).resolve()
            if not source.is_relative_to(ROOT) or not source.is_file():
                errors.append(f'{p.relative_to(ROOT)}: invalid excerpt source')
            elif match.group(2).strip() != source.read_text(encoding="utf-8").strip():
                errors.append(f'{p.relative_to(ROOT)}: excerpt differs from {source.relative_to(ROOT)}')
            else:
                checked += 1
    if errors:
        print('\n'.join(errors), file=sys.stderr)
        return 1
    print(f'Documentation: {checked} exact source excerpts checked; complete sources compile separately')
    return 0


if __name__ == '__main__':
    sys.exit(main())
