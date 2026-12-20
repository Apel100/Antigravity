"""
Task executor module for Antigravity v2 daemon.
Handles process execution (bash/python/rish), notification dispatch, logging,
and workspace UI waking.
"""

import os
import sys
import time
import json
import shlex
import threading
import subprocess
import urllib.request
from concurrent.futures import ThreadPoolExecutor

PREFIX = os.environ.get("PREFIX") or os.path.dirname(os.path.dirname(os.path.dirname(os.path.realpath(__file__))))
HOME = os.environ.get("HOME") or os.path.dirname(PREFIX)


def application_id_from_prefix():
    files_dir = os.path.dirname(os.path.normpath(PREFIX))
    if os.path.basename(files_dir) != "files":
        return ""
    return os.path.basename(os.path.dirname(files_dir))


AGY_APPLICATION_ID = (os.environ.get("AGY_APPLICATION_ID")
                      or os.environ.get("RISH_APPLICATION_ID")
                      or application_id_from_prefix())
RISH_BIN = os.path.join(PREFIX, "bin", "rish")
BASH_BIN = os.path.join(PREFIX, "bin", "bash")
CONFIG_DIR = os.path.join(HOME, ".gemini", "antigravity-app", "daemon")
TASKS_FILE = os.path.join(CONFIG_DIR, "tasks.json")
LOG_FILE = os.path.join(CONFIG_DIR, "daemon.log")
PID_FILE = os.path.join(CONFIG_DIR, "daemon.pid")
STOP_EVENT = threading.Event()

TASK_EXECUTOR = ThreadPoolExecutor(max_workers=4, thread_name_prefix="agy_worker")
RUNNING_JOBS = set()
RUNNING_LOCK = threading.Lock()
TASKS_LOCK = threading.Lock()


def log(msg):
    ts = time.strftime("%Y-%m-%d %H:%M:%S")
    formatted = f"[{ts}] {msg}"
    print(formatted, flush=True)
    try:
        os.makedirs(CONFIG_DIR, exist_ok=True)
        with open(LOG_FILE, "a", encoding="utf-8") as f:
            f.write(formatted + "\n")
    except Exception:
        pass


def notify(title, message, tag=None):
    log(f"Notification: {title} - {message}")
    cmd = ["agy-notify", "post", "-t", title, "-m", message]
    if tag:
        cmd.extend(["--tag", tag])
    try:
        subprocess.run(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    except Exception as e:
        log(f"Notification failed: {e}")


def load_tasks():
    if not os.path.isfile(TASKS_FILE):
        return []
    try:
        with open(TASKS_FILE, "r", encoding="utf-8") as f:
            data = json.load(f)
            return data if isinstance(data, list) else []
    except Exception as e:
        log(f"Error loading tasks: {e}")
        return []


def save_tasks(tasks):
    os.makedirs(CONFIG_DIR, exist_ok=True)
    tmp_path = f"{TASKS_FILE}.{os.getpid()}.{threading.get_ident()}.tmp"
    with open(tmp_path, "w", encoding="utf-8") as f:
        json.dump(tasks, f, indent=2, ensure_ascii=False)
    os.replace(tmp_path, TASKS_FILE)


def update_tasks_atomic(mutator):
    with TASKS_LOCK:
        tasks = load_tasks()
        mutator(tasks)
        save_tasks(tasks)


def wake_antigravity_app():
    if not AGY_APPLICATION_ID:
        log("Cannot wake app: application id was not supplied or derived from PREFIX")
        return
    log("Waking Antigravity activity to foreground...")
    command = [
        "am", "start", "-a", "android.intent.action.MAIN",
        "-c", "android.intent.category.LAUNCHER", "-p", AGY_APPLICATION_ID
    ]
    try:
        if os.path.isfile(RISH_BIN):
            subprocess.run(
                [RISH_BIN, "-c", " ".join(shlex.quote(part) for part in command)],
                stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=15
            )
        else:
            subprocess.run(command, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=15)
    except Exception as e:
        log(f"Cannot wake app: {e}")


def resolve_agy_command(prefix):
    base_dir = os.path.dirname(os.path.normpath(prefix))
    agy_candidates = [
        os.path.join(base_dir, "engine", "bin", "agy"),
        os.path.join(base_dir, "tmp", "engine", "bin", "agy"),
        os.path.join(base_dir, "runtime", "bin", "agy"),
    ]
    ld_candidates = [
        os.path.join(base_dir, "engine", "glibc", "lib", "ld-linux-aarch64.so.1"),
        os.path.join(base_dir, "runtime", "lib", "ld-linux-aarch64.so.1"),
        os.path.join(base_dir, "tmp", "engine", "glibc", "lib", "ld-linux-aarch64.so.1"),
    ]
    agy_bin = next((p for p in agy_candidates if os.path.isfile(p)), None)
    ld_bin = next((p for p in ld_candidates if os.path.isfile(p)), None)
    if agy_bin and ld_bin:
        lib_dirs = [
            os.path.join(base_dir, "runtime", "lib"),
            os.path.join(base_dir, "engine", "glibc", "lib"),
            os.path.join(base_dir, "tmp", "engine", "glibc", "lib"),
            os.path.join(prefix, "lib"),
        ]
        lib_path = ":".join([d for d in lib_dirs if os.path.isdir(d)])
        return [ld_bin, "--library-path", lib_path, agy_bin], lib_path, True

    usr_agy = os.path.join(prefix, "bin", "agy")
    if os.path.isfile(usr_agy) and os.access(usr_agy, os.X_OK):
        return [usr_agy], "", False
    return None, "", False


def _configure_env(env, prefix, home, base_dir, lib_path="", using_glibc_loader=False):
    if using_glibc_loader:
        env.pop("LD_PRELOAD", None)
    elif lib_path:
        env["LD_LIBRARY_PATH"] = lib_path
    else:
        existing_ld = env.get("LD_LIBRARY_PATH", "")
        prefix_lib = os.path.join(prefix, "lib")
        env["LD_LIBRARY_PATH"] = f"{prefix_lib}:{existing_ld}" if existing_ld else prefix_lib

    tmp_dir = os.path.join(base_dir, "tmp")
    os.makedirs(tmp_dir, exist_ok=True)
    app_data_dir = os.path.join(home, ".gemini", "antigravity-cli")
    os.makedirs(app_data_dir, exist_ok=True)

    env["TMPDIR"] = tmp_dir
    env["ANTIGRAVITY_APP_DATA_DIR"] = app_data_dir
    env["GODEBUG"] = "netdns=cgo"

    cert_file = os.path.join(prefix, "etc", "tls", "cert.pem")
    if os.path.isfile(cert_file):
        env["SSL_CERT_FILE"] = cert_file
        env["CURL_CA_BUNDLE"] = cert_file
    openssl_conf = os.path.join(prefix, "etc", "tls", "openssl.cnf")
    if os.path.isfile(openssl_conf):
        env["OPENSSL_CONF"] = openssl_conf
    resolv_conf = os.path.join(base_dir, "resolv.conf")
    if os.path.isfile(resolv_conf):
        env["RESOLV_CONF"] = resolv_conf


def extract_ai_stream_output(raw_stdout):
    text_chunks = []
    final_result = ""
    for line in (raw_stdout or "").splitlines():
        s = line.strip()
        if not s or not s.startswith("{"):
            continue
        try:
            obj = json.loads(s)
        except Exception:
            continue
        if isinstance(obj, dict):
            msg_type = obj.get("type", "")
            if msg_type == "result" and isinstance(obj.get("result"), str):
                final_result = obj["result"].strip()
            elif msg_type in ("assistant", "message", "text_delta"):
                delta = obj.get("text") or obj.get("delta") or ""
                if isinstance(delta, str) and delta:
                    text_chunks.append(delta)
                msg = obj.get("message")
                if isinstance(msg, dict):
                    for part in msg.get("content", []) or []:
                        if isinstance(part, dict) and part.get("type") == "text" and isinstance(part.get("text"), str):
                            text_chunks.append(part["text"])
            elif isinstance(obj.get("response"), str):
                final_result = obj["response"].strip()
    combined = final_result or "".join(text_chunks).strip()
    return combined or (raw_stdout or "").strip()


def _load_gateway_token(prefix, home):
    tok = os.environ.get("AGY_GATEWAY_TOKEN", "").strip()
    if tok:
        return tok
    base_dir = os.path.dirname(os.path.normpath(prefix))
    for candidate in (
        os.path.join(home, ".gemini", "gateway_token"),
        os.path.join(base_dir, ".gemini", "gateway_token"),
    ):
        try:
            with open(candidate, "r", encoding="utf-8") as f:
                val = f.read().strip()
                if val:
                    return val
        except OSError:
            pass
    return ""


def _call_gateway_wakelock(action, prefix, home, timeout_ms=900000):
    payload = json.dumps({"action": action, "timeoutMs": timeout_ms}).encode("utf-8")
    headers = {"Content-Type": "application/json"}
    token = _load_gateway_token(prefix, home)
    if token:
        headers["X-Agy-Token"] = token
    req = urllib.request.Request(
        "http://127.0.0.1:45161/wakelock",
        data=payload,
        headers=headers,
        method="POST",
    )
    try:
        with urllib.request.urlopen(req, timeout=3) as resp:
            data = json.loads(resp.read().decode("utf-8"))
            return bool(data.get("ok", True))
    except Exception:
        return False


def run_task_worker(task):
    task_id = task.get("id", "unknown")
    name = task.get("name", task_id)
    command = task.get("command", "")
    prompt = task.get("prompt", "")
    project = task.get("project")
    convo_id = task.get("conversation_id")
    wake_app = task.get("wake_app", False)
    is_ai_prompt = bool(not command and prompt)

    with RUNNING_LOCK:
        RUNNING_JOBS.add(task_id)

    log(f"Worker started for task [{name}] (ID: {task_id})")
    notify("Antigravity Daemon", f"Running {'AI ' if is_ai_prompt else ''}task: {name}", tag=f"task_{task_id}")

    start_t = time.time()
    success = False
    output = ""
    env = os.environ.copy()
    prefix = env.get("PREFIX", "/data/user/0/id.vern.antigravity/files/usr")
    home = env.get("HOME", "/data/user/0/id.vern.antigravity/files/home")
    base_dir = os.path.dirname(os.path.normpath(prefix))
    env["PATH"] = f"{prefix}/bin:{base_dir}/engine/bin:{env.get('PATH', '')}"
    env["HOME"] = home
    if convo_id:
        env["AGY_CONVERSATION_ID"] = convo_id
    if project:
        env["AGY_PROJECT_DIR"] = project

    cwd = project if (project and os.path.isdir(project)) else home

    wakelock_acquired = _call_gateway_wakelock("acquire", prefix, home, timeout_ms=900000)
    worker_done = threading.Event()

    def _renew_wakelock_loop():
        while not worker_done.wait(240) and not STOP_EVENT.is_set():
            _call_gateway_wakelock("renew", prefix, home, timeout_ms=900000)

    if wakelock_acquired:
        threading.Thread(target=_renew_wakelock_loop, daemon=True, name=f"wl_{task_id}").start()

    try:
        try:
            if is_ai_prompt:
                cmd_prefix, lib_path, using_glibc = resolve_agy_command(prefix)
                if not cmd_prefix:
                    raise FileNotFoundError(f"Antigravity binary not found under {base_dir}/engine/bin/agy or {prefix}/bin/agy")
                _configure_env(env, prefix, home, base_dir, lib_path=lib_path, using_glibc_loader=using_glibc)
                timeout_sec = int(task.get("timeout_sec", 600))
                args = list(cmd_prefix) + ["--print", "--output-format", "stream-json", "--print-timeout", f"{max(30, timeout_sec)}s"]
                model = task.get("model")
                if isinstance(model, str) and model.strip():
                    args.extend(["--model", model.strip()])
                effort = task.get("effort")
                if isinstance(effort, str) and effort.strip():
                    args.extend(["--effort", effort.strip()])
                args.append(prompt)

                res = subprocess.run(
                    args,
                    stdout=subprocess.PIPE,
                    stderr=subprocess.PIPE,
                    text=True,
                    timeout=timeout_sec,
                    env=env,
                    cwd=cwd
                )
                success = (res.returncode == 0)
                parsed = extract_ai_stream_output(res.stdout)
                err_text = (res.stderr or "").strip()
                output = parsed if parsed else err_text
                if err_text and not success:
                    output = f"{parsed}\n[stderr]\n{err_text}".strip()
            else:
                res = subprocess.run(
                    command,
                    shell=True,
                    stdout=subprocess.PIPE,
                    stderr=subprocess.STDOUT,
                    text=True,
                    timeout=task.get("timeout_sec", 600),
                    env=env,
                    cwd=cwd,
                    executable=BASH_BIN if os.path.isfile(BASH_BIN) else "/system/bin/sh"
                )
                success = (res.returncode == 0)
                output = res.stdout.strip()
        except subprocess.TimeoutExpired:
            output = "Task timed out."
            log(f"Task [{name}] timed out.")
        except Exception as e:
            output = f"Execution error: {e}"
            log(f"Task [{name}] failed: {e}")

        duration = int(time.time() - start_t)
        status_str = "Completed successfully" if success else "Failed"
        log(f"Task [{name}] {status_str} in {duration}s. Output summary: {output[:200]}")

        try:
            os.makedirs(os.path.join(CONFIG_DIR, "logs"), exist_ok=True)
            out_file = os.path.join(CONFIG_DIR, "logs", f"task_{task_id}_last_output.txt")
            with open(out_file, "w", encoding="utf-8") as f:
                f.write(output)
        except Exception:
            pass

        preview = " ".join((output or "").split())[:120]
        notify_title = f"AI Task {status_str}: {name}" if is_ai_prompt else f"Task {status_str}: {name}"
        notify_body = f"Finished in {duration}s. {preview}" if preview else f"Finished in {duration}s."
        notify(notify_title, notify_body, tag=f"task_done_{task_id}")

        if wake_app:
            wake_antigravity_app()

        try:
            def _record_completion(all_tasks):
                for t in all_tasks:
                    if t.get("id") == task_id:
                        t["last_run_status"] = "success" if success else "failed"
                        t["last_run_duration"] = duration
                        t["last_run_ts"] = time.time()
                        t["last_output"] = output[:1000]
                        break
            update_tasks_atomic(_record_completion)
        except Exception as e:
            log(f"Error saving task completion status: {e}")
    finally:
        worker_done.set()
        if wakelock_acquired:
            _call_gateway_wakelock("release", prefix, home)
        with RUNNING_LOCK:
            RUNNING_JOBS.discard(task_id)


def execute_action_async(task):
    task_id = task.get("id", "unknown")
    with RUNNING_LOCK:
        if task_id in RUNNING_JOBS:
            log(f"Task [{task_id}] already running. Skipping overlap.")
            return
    TASK_EXECUTOR.submit(run_task_worker, task)
