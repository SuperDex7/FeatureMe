# The nginx.conf and docker-compose files in deploy.yml are sent to the server inside
# single quotes ('commands=["cat > ... EOF"]'). An apostrophe in them (e.g. "Let's")
# ends the quotes early and the deploy fails halfway. This fails the run first instead.
import re
import sys

text = open(".github/workflows/deploy.yml", encoding="utf-8").read()
bad = []
for block in re.finditer(r'commands=\["cat > [^\n]*\n(.*?)\n\s*EOF"\]\'', text, re.S):
    start = text.count("\n", 0, block.start(1)) + 1
    for i, line in enumerate(block.group(1).splitlines()):
        # ${{ ... }} is filled in by GitHub before the shell runs, so quotes inside it are fine
        if "'" in re.sub(r"\$\{\{.*?\}\}", "", line):
            bad.append(f"  deploy.yml line {start + i}: {line.strip()}")
if bad:
    print("Apostrophes inside the single-quoted deploy commands (remove them):")
    print("\n".join(bad))
    sys.exit(1)
print("Deploy commands: quoting OK")
