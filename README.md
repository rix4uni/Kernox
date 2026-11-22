# Kernox for Burp Suite

Run any bug bounty CLI tool (katana, ffuf, httpx, nuclei, subfinder, gau, sqlmap, ...) straight from Burp's
right-click menu. Kernox fills your command template with data from the selected requests, writes a run
script, and opens it in a real terminal window. No need to port every tool into a Burp extension.

```
Right-click → Extensions → Kernox
   ├── Kernox      ▸  Recon / Subdomains / Vulnerabilities / Wordlists / Payloads
   ├── katana      ▸  Crawl / Crawl through Burp / Crawl with session / Headless / JS files
   ├── ffuf        ▸  Directory / Under current path / Highlighted part / Params / Vhosts
   ├── Other Tools ▸  httpx / naabu / nuclei / subfinder / gau / waybackurls / arjun / gf / sqlmap / dalfox / ...
   ├── Run custom command...
   ├── Runs
   └── Settings
```

## Build

Needs a JDK 17+ (no Gradle required):

```powershell
.\build.ps1        # Windows
```
```bash
./build.sh         # Linux / macOS
```

Output: `dist/kernox.jar`. If you have Gradle, `gradle jar` works too (`build/libs/kernox-1.0.0.jar`).

## Install

Burp → **Extensions → Installed → Add** → Extension type **Java** → select `dist/kernox.jar`.
A **Kernox** tab appears. Open **Kernox → Terminal → Open test terminal** to check that your tools are found.

## Settings tab

| Sub-tab | What it does |
|---|---|
| **Tools** | Add, edit, reorder, enable or disable tools. Each tool has a group (submenu), icon, input type, mode, command, and optional auto-import. Includes a live preview against the last request you right-clicked, plus Import/Export of JSON tool packs and Reset to defaults. |
| **Variables** | Your own `{{NAME}}` values (wordlists, thread counts...), plus a reference of all built-in placeholders. |
| **Terminal** | Shell (WSL / Git Bash / bash / zsh / cmd / PowerShell), terminal (Windows Terminal, conhost, GNOME, Konsole, kitty, Alacritty, xterm, macOS Terminal, iTerm, built-in, custom), what happens when the tool finishes, script prelude, output folder, Burp proxy settings, and import settings. |
| **Runs** | Every launched run: status, exit code, line count, and a live output viewer. Buttons for open output/folder, **Import URLs to Burp**, re-run, stop, and copy command. |

## Tools: what goes in, what comes out

Each tool needs a certain kind of input. httpx takes a host and gives back a live URL; katana takes a URL
and gives back the URLs it found:

```bash
echo "example.com" | httpx -silent                    # → https://example.com
echo "https://www.example.com" | katana -duc -silent  # → https://www.example.com/index.php?id=test
```

| Tool | Example input | Example output |
|---|---|---|
| Kernox - Recon | `example.com` | `https://api.example.com [200] [API Docs] [nginx]` |
| Kernox - Subdomains | `example.com` | `api.example.com` |
| Kernox - Vulnerabilities | `https://app.example.com/login` | `[git-config] [http] [medium] https://app.example.com/.git/config` |
| Kernox - Wordlists | `https://app.example.com` | `admin` (one word per line) |
| Kernox - Payloads | `example.com` | `https://example.com/search?q=FUZZ` |
| katana - Crawl | `https://www.example.com` | `https://www.example.com/index.php?id=test` |
| katana - JS files only | `https://app.example.com` | `https://app.example.com/static/main.js` |
| ffuf - Directory fuzz | `https://app.example.com` | `admin  [Status: 301, Size: 0, Words: 1]` |
| ffuf - Fuzz highlighted part | `GET /api/v1?id=FUZZ` | `42  [Status: 200, Size: 512]` |
| ffuf - Parameter discovery | `https://app.example.com/search` | `debug  [Status: 200, Size: 2048]` |
| httpx | `example.com` | `https://example.com [200] [Example Domain] [nginx]` |
| naabu | `example.com` | `example.com:443` |
| nuclei | `https://example.com` | `[tech-detect:nginx] [http] [info] https://example.com` |
| subfinder | `example.com` | `api.example.com` |
| gau | `example.com` | `https://example.com/login?redirect=/home` |
| waybackurls | `example.com` | `http://example.com/old/admin.php` |
| arjun | `https://example.com/search` | `https://example.com/search: q, debug, page` |
| gf (xss) | `https://example.com/search?q=test` | `https://example.com/search?q=test` |
| sqlmap | raw request `POST /login ... username=admin` | `Parameter: username (POST) is vulnerable` |
| dalfox | `https://example.com/search?q=test` | `[POC][V][GET] https://example.com/search?q=<svg/onload=alert(1)>` |

Every tool has **Example input** / **Example output** fields in the Tools tab. They show in the Tools
table, in the right-click menu tooltip, and in the Help tab.

## Placeholders

Write these inside a tool's command. When you click the tool, Kernox replaces each one with a value taken
from the request you right-clicked. The examples assume you right-clicked `GET https://app.example.com/api/v1?id=1`.

| Placeholder | Example input (what Kernox puts in) | Example command | Example output |
|---|---|---|---|
| `{{INPUT}}` | `https://app.example.com/api/v1?id=1` | `echo "{{INPUT}}" \| katana -duc -silent` | `https://app.example.com/api/v1/users` |
| `{{INPUT_FILE}}` | `input.txt` (one value per line) | `httpx -l {{INPUT_FILE}} -silent` | `https://app.example.com` |
| `{{URL}}` | `https://app.example.com/api/v1?id=1` | `nuclei -u {{URL}} -silent` | `[cors-misconfig] [http] [info] https://app.example.com/api/v1?id=1` |
| `{{URL_NOQUERY}}` | `https://app.example.com/api/v1` | `ffuf -u {{URL_NOQUERY}}/FUZZ -w words.txt -s` | `users` |
| `{{BASEURL}}` | `https://app.example.com` | `ffuf -u {{BASEURL}}/FUZZ -w dirs.txt -s` | `admin` |
| `{{HOST}}` | `app.example.com` | `echo "{{HOST}}" \| httpx -silent` | `https://app.example.com` |
| `{{DOMAIN}}` | `example.com` | `subfinder -d {{DOMAIN}} -silent` | `api.example.com` |
| `{{PORT}}` | `443` | `naabu -host {{HOST}} -p {{PORT}} -silent` | `app.example.com:443` |
| `{{SCHEME}}` | `https` | `ffuf -request req.txt -request-proto {{SCHEME}} -w ids.txt` | `42  [Status: 200, Size: 512]` |
| `{{PATH}}` / `{{QUERY}}` / `{{METHOD}}` | `/api/v1` / `id=1` / `GET` | `curl -s -X {{METHOD}} {{URL}}` | `{"id":1,"name":"alice"}` |
| `{{SELECTION}}` | `admin.example.com` (highlighted) | `echo "{{SELECTION}}" \| httpx -silent` | `https://admin.example.com` |
| `{{REQUEST_FILE}}` | `request.txt` (raw request) | `sqlmap -r {{REQUEST_FILE}} --batch` | `Parameter: id (GET) is vulnerable` |
| `{{FUZZ_REQUEST_FILE}}` | `GET /api/v1?id=FUZZ HTTP/1.1 ...` | `ffuf -request {{FUZZ_REQUEST_FILE}} -w ids.txt` | `42  [Status: 200, Size: 512]` |
| `{{RESPONSE_FILE}}` | `response.txt` (raw response) | `grep -o 'api_key=[^"]*' {{RESPONSE_FILE}}` | `api_key=abc123` |
| `{{COOKIE}}` | `session=abc123` | `katana -u {{URL}} -H 'Cookie: {{COOKIE}}' -silent` | `https://app.example.com/account` |
| `{{HEADER_FLAGS}}` | `-H 'Cookie: session=abc123'` | `katana -u {{URL}} {{HEADER_FLAGS}} -silent` | `https://app.example.com/account` |
| `{{HEADERS}}` / `{{USER_AGENT}}` | every header, one per line / `Mozilla/5.0 ...` | `echo "{{HEADERS}}" \| grep -i cookie` | `Cookie: session=abc123` |
| `{{PROXY}}` | `http://127.0.0.1:8080` | `katana -u {{URL}} -proxy {{PROXY}} -silent` | same URLs + requests appear in Burp HTTP history |
| `{{PROXY_HOST}}` / `{{PROXY_PORT}}` | `127.0.0.1` / `8080` | `echo "{{PROXY_PORT}}"` | `8080` |
| `{{OUTPUT}}` | `~/Kernox/runs/.../crawl_app.example.com.txt` | `katana -u {{URL}} -silent \| tee {{OUTPUT}}` | results printed and saved to the file |
| `{{RUN_DIR}}` / `{{OUTDIR}}` | `~/Kernox/runs/<run>` / `~/Kernox/runs` | `sqlmap -r req.txt --output-dir {{RUN_DIR}}/sqlmap` | sqlmap files saved in that folder |
| `{{TOOL}}` / `{{TIMESTAMP}}` / `{{DATE}}` / `{{COUNT}}` | `Crawl` / `20261119-153000` / `2026-11-19` / `3` | `tee scan_{{TIMESTAMP}}.txt` | file `scan_20261119-153000.txt` |
| `{{WORDLIST}}` etc. | `/usr/share/seclists/.../raft-medium-directories.txt` | `ffuf -u {{BASEURL}}/FUZZ -w {{WORDLIST}} -s` | `admin` |
| `{{ASK:Label\|default}}` | what you type in the popup, e.g. `xss` | `cat urls.txt \| gf {{ASK:gf pattern\|xss}}` | `https://app.example.com/search?q=test` |
| `{{IFHTTPS:text}}` / `{{IFHTTP:text}}` | `--force-ssl` (https targets only) | `sqlmap -r req.txt {{IFHTTPS:--force-ssl}}` | runs `sqlmap -r req.txt --force-ssl` |

Values are inserted exactly as they are. On WSL and Git Bash, file paths (and variables that look like
Windows paths) are converted automatically (`D:\x` → `/mnt/d/x`).

### Input types and modes

- **Input** sets what `{{INPUT}}` / `{{INPUT_FILE}}` contain: URL, base URL, host, root domain, highlighted text, raw request file, or none.
- **Combined** runs once with all unique values. **Per item** opens one terminal per unique value (with a confirmation above the limit set in Terminal).

## Example

```
echo "{{INPUT}}" | katana -duc -silent -nc -jc -concurrency 10 -parallelism 10 -depth 7 -timeout 30 -aff | tee {{OUTPUT}}
```

Every run gets its own folder (default `~/Kernox/runs/<time>_<tool>_<host>/`) containing `input.txt`,
`request.txt`, the generated `run.sh`, the output file, and `.exitcode`. Kernox watches that file to
mark the run as done.

## Getting results back into Burp

- Add `-proxy {{PROXY}}` (katana, nuclei, httpx) or `-replay-proxy {{PROXY}}` (ffuf) so traffic shows up in Proxy history.
- Or use **Runs → Import URLs to Burp** (or tick *auto-import* on a tool). Every URL in the output is requested through Burp and added to the site map with a note and a cyan highlight. By default only in-scope URLs are imported.

### WSL notes

- Go tools live in `~/go/bin`. Keep *Start bash with -i* on, or export PATH in the script prelude.
- `{{PROXY}}` from WSL2: with mirrored networking `127.0.0.1` works. With NAT networking, tick
  *use the Windows host IP* and make the Burp listener bind to all interfaces.

## Project layout

```
src/main/java/com/kernox/
  KernoxExtension.java      entry point
  config/                   Tool, Settings, ShellKind, TerminalProfile, ConfigStore (persistence + import/export)
  core/                     InvocationContext/Target (request → values), TemplateEngine, Scripts (script + terminal
                            command lines), Launcher, RunManager, ProxyDetector, UrlImporter
  ui/                       KernoxMenu (context menu), MainTab + Tools/Variables/Terminal/Runs/Help panels, Icons
src/main/resources/kernox/presets.json   default tools
```
