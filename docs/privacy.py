"""Makes docs/privatnost.html (for the web address that Google Play asks for) from the text in the app and the contact in strings.xml.
Run from the root of the project: python3 docs/privacy.py"""
import html, re, sys
contact = re.search(r'name="privacy_contact">(.*?)<', open('app/src/main/res/values/strings.xml', encoding='utf-8').read()).group(1)

def part(path, title, questions):
    out = [f'<h1>{title}</h1>', '<p>Rupometar (rs.rupometar.app), DMSoft Apps</p>']
    for line in open(path, encoding='utf-8').read().split('\n'):
        if line.startswith('## '): out.append(f'<h2>{html.escape(line[3:])}</h2>')
        elif line.strip(): out.append(f'<p>{html.escape(line)}</p>')
    if contact: out += [f'<h2>{questions}</h2>', f'<p>{contact}</p>']
    return '\n'.join(out)

page = f'''<!DOCTYPE html>
<html lang="sr-Latn"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Rupometar: politika privatnosti / privacy policy</title>
<style>body{{font:17px/1.55 system-ui,sans-serif;max-width:42rem;margin:2rem auto;padding:0 1rem;color:#202328;background:#f4f1ea}}h1{{margin-top:3rem}}h2{{font-size:1.15rem;margin-top:2rem}}</style></head>
<body>
<p><a href="#en">English</a></p>
{part('app/src/main/res/raw/privacy.txt', 'Politika privatnosti', 'Pitanja')}
<section id="en" lang="en">
{part('docs/privacy-en.txt', 'Privacy policy', 'Questions')}
</section>
</body></html>
'''
open('docs/privatnost.html', 'w', encoding='utf-8').write(page)
if not contact: print('No contact yet: write it into privacy_contact in strings.xml and run this again.', file=sys.stderr)
