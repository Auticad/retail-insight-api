#!/usr/bin/env python3
"""Genera docs/documentazione.html (sito GitHub Pages) dai file Markdown in documentazione/.

Uso:  python3 tools/build_pages.py        (richiede:  pip install markdown)
I blocchi ```mermaid diventano <pre class="mermaid">, disegnati nel browser da Mermaid.
"""
import html
import pathlib
import re

import markdown

ROOT = pathlib.Path(__file__).resolve().parent.parent
SRC = sorted((ROOT / "documentazione").glob("[0-9][0-9]-*.md"))

CSS = """
:root{--accent:#206bc4;--ink:#1d273b;--muted:#5c677d;--line:#e6e8ec;--soft:#f6f8fb}
*{box-sizing:border-box}
body{margin:0;background:#fff;color:var(--ink);font:16px/1.65 "Segoe UI",system-ui,-apple-system,Roboto,Arial,sans-serif}
.page{max-width:900px;margin:0 auto;padding:24px 20px 80px}
nav.top{display:flex;gap:18px;flex-wrap:wrap;font-size:14px;margin-bottom:28px;padding-bottom:12px;border-bottom:1px solid var(--line)}
nav.top a{color:var(--accent);text-decoration:none}
h1{font-size:30px;margin:46px 0 10px;border-bottom:2px solid var(--accent);padding-bottom:6px}
h2{font-size:22px;margin:34px 0 8px}h3{font-size:18px;margin:26px 0 6px}
a{color:var(--accent)}
table{border-collapse:collapse;width:100%;margin:14px 0;font-size:14.5px;display:block;overflow-x:auto}
th,td{border:1px solid var(--line);padding:7px 10px;text-align:left;vertical-align:top}
th{background:var(--soft)}
code{background:#eef2f7;padding:1px 5px;border-radius:4px;font:13.5px/1.4 "IBM Plex Mono",Consolas,monospace}
pre{background:var(--soft);border-left:3px solid var(--accent);padding:12px 14px;overflow-x:auto;border-radius:0 6px 6px 0}
pre code{background:none;padding:0}
pre.mermaid{background:#fff;border:1px solid var(--line);border-left:1px solid var(--line);text-align:center;padding:14px;border-radius:8px}
.toc{background:var(--soft);border:1px solid var(--line);border-radius:8px;padding:12px 20px;margin:18px 0}
.toc ol{margin:6px 0 6px 18px;padding:0}
@media print{pre,table,.mermaid{break-inside:avoid}pre{white-space:pre-wrap}}
"""


def render(path: pathlib.Path) -> str:
    text = path.read_text(encoding="utf-8")
    placeholders = []

    def keep(m):
        placeholders.append(html.escape(m.group(1)))
        return f"\n\nMERMAIDPLACEHOLDER{len(placeholders) - 1}\n\n"

    text = re.sub(r"```mermaid\n(.*?)```", keep, text, flags=re.S)
    body = markdown.markdown(text, extensions=["tables", "fenced_code", "sane_lists"])
    for i, src in enumerate(placeholders):
        body = body.replace(f"<p>MERMAIDPLACEHOLDER{i}</p>", f'<pre class="mermaid">{src}</pre>')
    # i collegamenti tra i file .md diventano ancore della stessa pagina
    body = re.sub(r'href="(?:\.\./documentazione/|\./)?(\d\d)-[^"]*\.md"', r'href="#doc-\1"', body)
    return f'<section id="doc-{path.name[:2]}">{body}</section>'


def main() -> None:
    sections = [render(p) for p in SRC]
    toc = "".join(
        f'<li><a href="#doc-{p.name[:2]}">{re.sub(r"^# [0-9]+\. ", "", p.read_text(encoding="utf-8").splitlines()[0])}</a></li>'
        for p in SRC
    )
    page = f"""<!doctype html>
<html lang="it">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Documentazione · Retail Insight API</title>
<style>{CSS}</style>
</head>
<body>
<div class="page">
<nav class="top"><a href="index.html">&larr; Retail Insight API</a><a href="guide/">Guide del corso</a><a href="https://github.com/Auticad/retail-insight-api">Repository</a></nav>
<h1 style="margin-top:0">Documentazione</h1>
<p>Documentazione dettagliata del progetto, generata dai file in <code>documentazione/</code> del repository. I grafici sono disegnati nel browser con Mermaid.</p>
<div class="toc"><strong>Indice</strong><ol>{toc}</ol></div>
{''.join(sections)}
</div>
<script type="module">
import mermaid from "https://cdn.jsdelivr.net/npm/mermaid@11/dist/mermaid.esm.min.mjs";
mermaid.initialize({{ startOnLoad: true, theme: "neutral", securityLevel: "strict" }});
</script>
</body>
</html>
"""
    (ROOT / "docs" / "documentazione.html").write_text(page, encoding="utf-8")
    print("scritto docs/documentazione.html", len(page), "byte,", len(SRC), "sezioni")


if __name__ == "__main__":
    main()
