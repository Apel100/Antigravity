package id.vern.antigravity.browser

import android.content.Context
import android.system.Os
import id.vern.antigravity.service.McpConfigService
import java.io.File

object AndroidBridgeInstaller {

    fun install(context: Context, binDir: File, filesDir: File) {
        val pythonPath = File(binDir, "python3").absolutePath
        val shebang = "#!$pythonPath"

        id.vern.antigravity.gateway.SystemGatewayServer.ensureGatewayToken(context)
        writeExecutable(File(binDir, "agy-browser"), buildBrowserCliScript(shebang))
        writeExecutable(File(binDir, "agy-device"), buildDeviceCliScript(shebang))
        writeExecutable(File(binDir, "agy-browser-mcp"), buildBrowserMcpScript(shebang))

        installBrowserSkill(filesDir)
        McpConfigService.ensureBuiltinBrowserMcp(context)
    }

    private fun writeExecutable(target: File, content: String) {
        try {
            if (!target.exists() || target.readText(Charsets.UTF_8) != content) {
                target.writeText(content, Charsets.UTF_8)
            }
            target.setReadable(true, false)
            target.setExecutable(true, false)
            try { Os.chmod(target.absolutePath, 493) } catch (_: Exception) {}
        } catch (_: Exception) {}
    }

    private fun installBrowserSkill(filesDir: File) {
        val skillContent = """
            ---
            name: android-browser
            description: Browse websites, interact with web pages (click, type, scroll, JS eval, screenshots), and access Android device clipboard/intents via the local Android WebView & Gateway bridge.
            ---

            # Android Browser & Device Bridge

            You have live access to the Android app's built-in Chromium WebView browser and device gateway (`127.0.0.1:45161`).

            ## Available Tools
            If the `android-browser` MCP server is active, prefer calling its MCP tools directly (`browser_navigate`, `browser_get_content`, `browser_click`, `browser_type`, `browser_scroll`, `browser_eval_js`, `browser_screenshot`, `browser_back`, `device_clipboard_get`, `device_clipboard_set`, `device_open_url`, `device_system_info`).

            You can also use the CLI helpers in bash:
            - `agy-browser open <url>` — Load a URL in the Android Chromium WebView
            - `agy-browser text` — Print current URL, title, and visible page text
            - `agy-browser elements` — List interactive elements with CSS selectors
            - `agy-browser click <selector>` — Click element by CSS selector or visible text
            - `agy-browser type <selector> <text> [--submit]` — Fill input fields
            - `agy-browser scroll [deltaY|--top|--bottom]` — Scroll the page
            - `agy-browser eval <js>` — Evaluate JavaScript on the page
            - `agy-browser screenshot [path]` — Capture a PNG screenshot (inspect with `read_file`)
            - `agy-device clipboard-get` / `agy-device clipboard-set <text>` — Read or write Android clipboard
            - `agy-device open-url <url>` — Open a URL in the user's external Android browser
            - `agy-device info` — Get Android device model, OS version, and battery percentage
        """.trimIndent() + "\n"

        val skillDirs = listOf(
            File(filesDir, ".gemini/config/skills/android-browser"),
            File(filesDir, "home/.gemini/config/skills/android-browser")
        )
        for (dir in skillDirs) {
            try {
                dir.mkdirs()
                val skillFile = File(dir, "SKILL.md")
                if (!skillFile.exists() || skillFile.readText(Charsets.UTF_8) != skillContent) {
                    skillFile.writeText(skillContent, Charsets.UTF_8)
                    skillFile.setReadable(true, false)
                }
            } catch (_: Exception) {}
        }
    }

    private fun buildBrowserCliScript(shebang: String): String = """$shebang
import json
import os
import sys
import urllib.error
import urllib.request

BASE = "http://127.0.0.1:45161"

def _load_token():
    tok = os.environ.get("AGY_GATEWAY_TOKEN", "").strip()
    if tok:
        return tok
    for candidate in (
        os.path.expanduser("~/.gemini/gateway_token"),
        os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", ".gemini", "gateway_token")),
    ):
        try:
            with open(candidate, "r", encoding="utf-8") as f:
                val = f.read().strip()
                if val:
                    return val
        except OSError:
            pass
    return ""

def call(endpoint, payload=None):
    data = json.dumps(payload or {}).encode("utf-8")
    headers = {"Content-Type": "application/json"}
    token = _load_token()
    if token:
        headers["X-Agy-Token"] = token
    req = urllib.request.Request(
        f"{BASE}/{endpoint}",
        data=data,
        headers=headers,
        method="POST",
    )
    try:
        with urllib.request.urlopen(req, timeout=35) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.URLError as e:
        return {"ok": False, "error": f"Gateway unreachable ({e}). Ensure Antigravity foreground service is running."}

def main():
    args = sys.argv[1:]
    if not args or args[0] in ("-h", "--help", "help"):
        print(
            "Usage: agy-browser <command> [args]\n"
            "Commands:\n"
            "  open <url>\n"
            "  text [--max N]\n"
            "  elements\n"
            "  html [--max N]\n"
            "  click <selector>\n"
            "  type <selector> <text> [--submit]\n"
            "  scroll [deltaY|--top|--bottom]\n"
            "  eval <script>\n"
            "  screenshot [path]\n"
            "  tabs | tab-new [url] | tab-switch <tabId> | tab-close <tabId>\n"
            "  console [--clear] | network [--clear]\n"
            "  back | forward | reload | status"
        )
        return

    cmd = args[0]
    if cmd == "open" and len(args) >= 2:
        res = call("browser/navigate", {"url": args[1]})
    elif cmd == "text":
        max_c = int(args[2]) if len(args) >= 3 and args[1] == "--max" else 25000
        res = call("browser/content", {"includeHtml": False, "maxChars": max_c})
        if res.get("ok"):
            print(f"URL: {res.get('url', '')}\nTitle: {res.get('title', '')}\n\n{res.get('text', '')}")
            return
    elif cmd == "elements":
        res = call("browser/content", {"includeHtml": False, "maxChars": 4000})
        if res.get("ok"):
            print(json.dumps(res.get("elements", []), indent=2, ensure_ascii=False))
            return
    elif cmd == "html":
        max_c = int(args[2]) if len(args) >= 3 and args[1] == "--max" else 25000
        res = call("browser/content", {"includeHtml": True, "maxChars": max_c})
        if res.get("ok"):
            print(res.get("html", ""))
            return
    elif cmd == "click" and len(args) >= 2:
        res = call("browser/click", {"selector": " ".join(args[1:])})
    elif cmd == "type" and len(args) >= 3:
        submit = "--submit" in args[3:]
        text_parts = [a for a in args[2:] if a != "--submit"]
        res = call("browser/type", {"selector": args[1], "text": " ".join(text_parts), "submit": submit})
    elif cmd == "scroll":
        payload = {}
        if len(args) >= 2:
            if args[1] == "--top":
                payload["toTop"] = True
            elif args[1] == "--bottom":
                payload["toBottom"] = True
            else:
                payload["deltaY"] = int(args[1])
        res = call("browser/scroll", payload)
    elif cmd == "eval" and len(args) >= 2:
        res = call("browser/eval", {"script": " ".join(args[1:])})
    elif cmd == "screenshot":
        payload = {"path": args[1]} if len(args) >= 2 else {}
        res = call("browser/screenshot", payload)
    elif cmd == "tabs":
        res = call("browser/tabs", {})
    elif cmd == "tab-new":
        payload = {"url": args[1]} if len(args) >= 2 else {}
        res = call("browser/tab/new", payload)
    elif cmd == "tab-switch" and len(args) >= 2:
        res = call("browser/tab/switch", {"tabId": args[1]})
    elif cmd == "tab-close" and len(args) >= 2:
        res = call("browser/tab/close", {"tabId": args[1]})
    elif cmd == "console":
        res = call("browser/console", {"clear": "--clear" in args[1:]})
    elif cmd == "network":
        res = call("browser/network", {"clear": "--clear" in args[1:]})
    elif cmd in ("back", "forward", "reload", "status"):
        res = call(f"browser/{cmd}", {})
    else:
        res = {"ok": False, "error": f"Unknown or incomplete command: {' '.join(args)}"}

    print(json.dumps(res, indent=2, ensure_ascii=False))
    if not res.get("ok", True):
        sys.exit(1)

if __name__ == "__main__":
    main()
"""

    private fun buildDeviceCliScript(shebang: String): String = """$shebang
import json
import os
import sys
import urllib.error
import urllib.request

BASE = "http://127.0.0.1:45161"

def _load_token():
    tok = os.environ.get("AGY_GATEWAY_TOKEN", "").strip()
    if tok:
        return tok
    for candidate in (
        os.path.expanduser("~/.gemini/gateway_token"),
        os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", ".gemini", "gateway_token")),
    ):
        try:
            with open(candidate, "r", encoding="utf-8") as f:
                val = f.read().strip()
                if val:
                    return val
        except OSError:
            pass
    return ""

def call(endpoint, payload=None):
    data = json.dumps(payload or {}).encode("utf-8")
    headers = {"Content-Type": "application/json"}
    token = _load_token()
    if token:
        headers["X-Agy-Token"] = token
    req = urllib.request.Request(
        f"{BASE}/{endpoint}",
        data=data,
        headers=headers,
        method="POST",
    )
    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.URLError as e:
        return {"ok": False, "error": f"Gateway unreachable ({e})"}

def main():
    args = sys.argv[1:]
    if not args or args[0] in ("-h", "--help", "help"):
        print("Usage: agy-device <clipboard-get|clipboard-set <text>|open-url <url>|toast <msg>|info|wakelock [acquire|release|status]>")
        return
    cmd = args[0]
    if cmd == "clipboard-get":
        res = call("clipboard", {})
    elif cmd == "clipboard-set" and len(args) >= 2:
        res = call("clipboard", {"text": " ".join(args[1:])})
    elif cmd == "open-url" and len(args) >= 2:
        res = call("open_url", {"url": args[1]})
    elif cmd == "toast" and len(args) >= 2:
        res = call("toast", {"message": " ".join(args[1:])})
    elif cmd == "info":
        res = call("system_info", {})
    elif cmd == "wakelock":
        action = args[1] if len(args) >= 2 else "status"
        res = call("wakelock", {"action": action})
    else:
        res = {"ok": False, "error": f"Unknown command: {' '.join(args)}"}
    print(json.dumps(res, indent=2, ensure_ascii=False))

if __name__ == "__main__":
    main()
"""

    private fun buildBrowserMcpScript(shebang: String): String = """$shebang
import json
import os
import sys
import urllib.error
import urllib.request

BASE = "http://127.0.0.1:45161"

def _load_token():
    tok = os.environ.get("AGY_GATEWAY_TOKEN", "").strip()
    if tok:
        return tok
    for candidate in (
        os.path.expanduser("~/.gemini/gateway_token"),
        os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", ".gemini", "gateway_token")),
    ):
        try:
            with open(candidate, "r", encoding="utf-8") as f:
                val = f.read().strip()
                if val:
                    return val
        except OSError:
            pass
    return ""

def call_gateway(endpoint, payload=None):
    data = json.dumps(payload or {}).encode("utf-8")
    headers = {"Content-Type": "application/json"}
    token = _load_token()
    if token:
        headers["X-Agy-Token"] = token
    req = urllib.request.Request(
        f"{BASE}/{endpoint}",
        data=data,
        headers=headers,
        method="POST",
    )
    try:
        with urllib.request.urlopen(req, timeout=35) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.URLError as e:
        return {"ok": False, "error": f"Android gateway unreachable: {e}"}

TOOLS = [
    {
        "name": "browser_navigate",
        "description": "Open a URL in the Android app's Chromium WebView browser and wait for the page to finish loading.",
        "inputSchema": {
            "type": "object",
            "properties": {
                "url": {"type": "string", "description": "Target URL to load"}
            },
            "required": ["url"]
        }
    },
    {
        "name": "browser_get_content",
        "description": "Extract the current page URL, title, visible text, and interactive elements (with CSS selectors) from the Android WebView browser.",
        "inputSchema": {
            "type": "object",
            "properties": {
                "include_html": {"type": "boolean", "description": "Whether to include outerHTML", "default": False},
                "max_chars": {"type": "integer", "description": "Max text characters to return", "default": 25000}
            }
        }
    },
    {
        "name": "browser_click",
        "description": "Click an element on the current page by CSS selector or matching button/link text.",
        "inputSchema": {
            "type": "object",
            "properties": {
                "selector": {"type": "string", "description": "CSS selector or visible element text"}
            },
            "required": ["selector"]
        }
    },
    {
        "name": "browser_type",
        "description": "Type text into an input or textarea matched by CSS selector, optionally submitting.",
        "inputSchema": {
            "type": "object",
            "properties": {
                "selector": {"type": "string", "description": "CSS selector for the input element"},
                "text": {"type": "string", "description": "Text to enter"},
                "submit": {"type": "boolean", "description": "Submit form or press Enter after typing", "default": False}
            },
            "required": ["selector", "text"]
        }
    },
    {
        "name": "browser_scroll",
        "description": "Scroll the current webpage vertically.",
        "inputSchema": {
            "type": "object",
            "properties": {
                "delta_y": {"type": "integer", "description": "Pixels to scroll vertically", "default": 600},
                "to_top": {"type": "boolean", "default": False},
                "to_bottom": {"type": "boolean", "default": False}
            }
        }
    },
    {
        "name": "browser_eval_js",
        "description": "Execute JavaScript in the current page (subject to Browser JS Policy).",
        "inputSchema": {
            "type": "object",
            "properties": {
                "script": {"type": "string", "description": "JavaScript code to run"}
            },
            "required": ["script"]
        }
    },
    {
        "name": "browser_screenshot",
        "description": "Capture a PNG screenshot of the current WebView page and return its file path.",
        "inputSchema": {
            "type": "object",
            "properties": {
                "path": {"type": "string", "description": "Optional output PNG path"}
            }
        }
    },
    {
        "name": "browser_back",
        "description": "Navigate back in the browser history.",
        "inputSchema": {"type": "object", "properties": {}}
    },
    {
        "name": "browser_tabs",
        "description": "Manage multi-tab WebView sessions (list, new, switch, close).",
        "inputSchema": {
            "type": "object",
            "properties": {
                "action": {"type": "string", "enum": ["list", "new", "switch", "close"], "default": "list"},
                "tab_id": {"type": "string", "description": "Tab ID for switch/close"},
                "url": {"type": "string", "description": "Optional initial URL for new tab"}
            }
        }
    },
    {
        "name": "browser_console",
        "description": "Read captured JS console.log/warn/error and window errors from the active tab.",
        "inputSchema": {
            "type": "object",
            "properties": {
                "tab_id": {"type": "string"},
                "clear": {"type": "boolean", "default": False}
            }
        }
    },
    {
        "name": "browser_network",
        "description": "Read captured fetch/XHR/HTTP network requests and errors from the active tab.",
        "inputSchema": {
            "type": "object",
            "properties": {
                "tab_id": {"type": "string"},
                "clear": {"type": "boolean", "default": False}
            }
        }
    },
    {
        "name": "device_clipboard_get",
        "description": "Read the current text from the Android device clipboard.",
        "inputSchema": {"type": "object", "properties": {}}
    },
    {
        "name": "device_clipboard_set",
        "description": "Copy text to the Android device clipboard.",
        "inputSchema": {
            "type": "object",
            "properties": {
                "text": {"type": "string", "description": "Text to place on clipboard"}
            },
            "required": ["text"]
        }
    },
    {
        "name": "device_open_url",
        "description": "Open a URL in the user's external Android browser app.",
        "inputSchema": {
            "type": "object",
            "properties": {
                "url": {"type": "string", "description": "URL to open externally"}
            },
            "required": ["url"]
        }
    },
    {
        "name": "device_system_info",
        "description": "Read Android device model, OS version, SDK level, and battery percentage.",
        "inputSchema": {"type": "object", "properties": {}}
    }
]

def dispatch_tool(name, args):
    if name == "browser_navigate":
        return call_gateway("browser/navigate", {"url": args.get("url", "")})
    if name == "browser_get_content":
        return call_gateway("browser/content", {
            "includeHtml": bool(args.get("include_html", False)),
            "maxChars": int(args.get("max_chars", 25000))
        })
    if name == "browser_click":
        return call_gateway("browser/click", {"selector": args.get("selector", "")})
    if name == "browser_type":
        return call_gateway("browser/type", {
            "selector": args.get("selector", ""),
            "text": args.get("text", ""),
            "submit": bool(args.get("submit", False))
        })
    if name == "browser_scroll":
        return call_gateway("browser/scroll", {
            "deltaY": int(args.get("delta_y", 600)),
            "toTop": bool(args.get("to_top", False)),
            "toBottom": bool(args.get("to_bottom", False))
        })
    if name == "browser_eval_js":
        return call_gateway("browser/eval", {"script": args.get("script", "")})
    if name == "browser_screenshot":
        payload = {"path": args["path"]} if args.get("path") else {}
        return call_gateway("browser/screenshot", payload)
    if name == "browser_back":
        return call_gateway("browser/back", {})
    if name == "browser_tabs":
        act = args.get("action", "list")
        if act == "new":
            return call_gateway("browser/tab/new", {"url": args.get("url", "")})
        if act == "switch":
            return call_gateway("browser/tab/switch", {"tabId": args.get("tab_id", "")})
        if act == "close":
            return call_gateway("browser/tab/close", {"tabId": args.get("tab_id", "")})
        return call_gateway("browser/tabs", {})
    if name == "browser_console":
        return call_gateway("browser/console", {"tabId": args.get("tab_id", ""), "clear": bool(args.get("clear", False))})
    if name == "browser_network":
        return call_gateway("browser/network", {"tabId": args.get("tab_id", ""), "clear": bool(args.get("clear", False))})
    if name == "device_clipboard_get":
        return call_gateway("clipboard", {})
    if name == "device_clipboard_set":
        return call_gateway("clipboard", {"text": args.get("text", "")})
    if name == "device_open_url":
        return call_gateway("open_url", {"url": args.get("url", "")})
    if name == "device_system_info":
        return call_gateway("system_info", {})
    return {"ok": False, "error": f"Unknown tool: {name}"}

def send(obj):
    sys.stdout.write(json.dumps(obj, ensure_ascii=False) + "\n")
    sys.stdout.flush()

def main():
    for line in sys.stdin:
        line = line.strip()
        if not line:
            continue
        try:
            req = json.loads(line)
        except Exception:
            continue
        req_id = req.get("id")
        method = req.get("method", "")
        params = req.get("params") or {}

        if method == "initialize":
            send({
                "jsonrpc": "2.0",
                "id": req_id,
                "result": {
                    "protocolVersion": "2024-11-05",
                    "capabilities": {"tools": {}},
                    "serverInfo": {"name": "android-browser", "version": "1.0.0"}
                }
            })
        elif method in ("notifications/initialized", "initialized"):
            continue
        elif method == "ping":
            if req_id is not None:
                send({"jsonrpc": "2.0", "id": req_id, "result": {}})
        elif method == "tools/list":
            send({"jsonrpc": "2.0", "id": req_id, "result": {"tools": TOOLS}})
        elif method == "tools/call":
            tool_name = params.get("name", "")
            tool_args = params.get("arguments") or {}
            res = dispatch_tool(tool_name, tool_args)
            is_err = not res.get("ok", True)
            send({
                "jsonrpc": "2.0",
                "id": req_id,
                "result": {
                    "content": [{"type": "text", "text": json.dumps(res, indent=2, ensure_ascii=False)}],
                    "isError": is_err
                }
            })
        elif req_id is not None:
            send({
                "jsonrpc": "2.0",
                "id": req_id,
                "error": {"code": -32601, "message": f"Method not found: {method}"}
            })

if __name__ == "__main__":
    main()
"""
}
