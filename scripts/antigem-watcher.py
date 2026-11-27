#!/usr/bin/env python3
"""Watches active AntiGem conversation transcripts and posts live status updates to StatusPulse."""

import glob
import json
import os
import re
import sys
import time
import urllib.request

BRAIN_DIR = os.path.expanduser("~/.gemini/antigravity-cli/brain")
HISTORY_DIR = os.path.expanduser("~/.antigem/memory/history")
ENDPOINT = os.environ.get("STATUSPULSE_URL", "http://127.0.0.1:8765/event")
POLL_INTERVAL = 1.5
ACTIVE_WINDOW_SECS = 600
IDLE_DONE_SECS = 45


def post_event(task_id: str, title: str, status: str, step: str, progress: int | None) -> None:
    body: dict = {
        "id": task_id,
        "title": title[:64],
        "status": status,
        "step": step[:140],
    }
    if progress is not None:
        body["progress"] = max(0, min(100, progress))
    payload = json.dumps(body).encode("utf-8")
    req = urllib.request.Request(
        ENDPOINT,
        data=payload,
        headers={"Content-Type": "application/json"},
        method="POST",
    )
    try:
        with urllib.request.urlopen(req, timeout=2):
            pass
    except Exception:
        pass


def load_history_metadata() -> dict[str, tuple[str, str]]:
    """Map 8-char conv prefix -> (project_name, chat_title) from history INDEX.md files."""
    meta: dict[str, tuple[str, str]] = {}
    for index_path in glob.glob(os.path.join(HISTORY_DIR, "*", "INDEX.md")):
        project_name = os.path.basename(os.path.dirname(index_path)).rsplit("-", 1)[0]
        try:
            with open(index_path, "r", encoding="utf-8", errors="replace") as f:
                lines = f.readlines()
        except OSError:
            continue

        for line in lines[:10]:
            if line.startswith("Project:"):
                proj_path = line.split("Project:", 1)[1].strip()
                if proj_path:
                    project_name = os.path.basename(proj_path.rstrip("/")) or project_name
                break

        for line in lines:
            m = re.match(
                r"^- \S+\s+·\s+[^·]+·\s+\d{4}-\d{2}-\d{2}_([0-9a-fA-F]{8})_[^·]+\s+·\s+(.+)$",
                line.strip(),
            )
            if m:
                prefix = m.group(1).lower()
                title = m.group(2).strip()
                meta[prefix] = (project_name, title)
    return meta


def clean_user_text(raw: str) -> str:
    m = re.search(r"<USER_REQUEST>\s*(.*?)\s*</USER_REQUEST>", raw, re.DOTALL)
    text = m.group(1) if m else raw
    text = re.sub(r"<antigem-expansion[^>]*>.*?</antigem-expansion>", "", text, flags=re.DOTALL)
    return " ".join(text.split())


def infer_chat_meta_from_transcript(path: str) -> tuple[str, str]:
    project_name = ""
    chat_title = ""
    try:
        with open(path, "r", encoding="utf-8", errors="replace") as f:
            for i, line in enumerate(f):
                if i > 40 and chat_title:
                    break
                try:
                    obj = json.loads(line)
                except json.JSONDecodeError:
                    continue
                if obj.get("type") == "USER_INPUT" and not chat_title:
                    txt = clean_user_text(obj.get("content", ""))
                    if txt:
                        chat_title = txt[:28] + ("…" if len(txt) > 28 else "")
                content = obj.get("content", "")
                if not project_name and "/files/home/" in content:
                    m = re.search(r"/files/home/([A-Za-z0-9._-]+)", content)
                    if m and m.group(1) not in (".gemini", ".antigem", ".config"):
                        project_name = m.group(1)
    except OSError:
        pass
    return project_name, chat_title


def summarize_entry(entry: dict, steps_in_turn: int) -> tuple[str, str, int | None] | None:
    entry_type = entry.get("type", "")
    raw_status = str(entry.get("status", "")).upper()
    progress = min(92, 15 + steps_in_turn * 12)

    if entry_type == "SYSTEM_MESSAGE":
        content = str(entry.get("content", "")).lower()
        if "canceled" in content or "stopped" in content:
            return "error", "Stopped", progress
        return None

    if raw_status == "ERROR":
        return "error", f"Error in {entry_type or 'step'}", progress

    if entry_type == "USER_INPUT":
        txt = clean_user_text(entry.get("content", ""))
        preview = txt[:55] + ("…" if len(txt) > 55 else "")
        return "running", (f"Request: {preview}" if preview else "Processing request…"), 10

    if entry_type == "PLANNER_RESPONSE":
        if raw_status == "DONE" and entry.get("content") and not entry.get("tool_calls"):
            return "success", "Response complete", 100
        thinking = " ".join(str(entry.get("thinking", "")).split())
        if thinking:
            first_sentence = thinking.split(". ")[0][:90]
            return "running", first_sentence, progress
        return "running", "Planning next step…", progress

    if entry_type == "GENERIC":
        content = str(entry.get("content", ""))
        m = re.search(r"Task Description:\s*(.+)", content)
        if m:
            return "running", m.group(1).strip()[:90], progress
        if "Command exited with code 0" in content:
            return "running", "Command succeeded, continuing…", progress
        if "Command exited with code" in content:
            return "running", "Command finished, checking output…", progress
        if "Created file." in content or "Made " in content:
            return "running", "Updated project files…", progress
        return "running", "Running tool…", progress

    summary = entry.get("toolSummary") or entry.get("tool_name") or entry_type.replace("_", " ").title()
    return "running", str(summary)[:90], progress


def main() -> None:
    offsets: dict[str, int] = {}
    turn_start_step: dict[str, int] = {}
    last_sent: dict[str, tuple[str, str, int | None]] = {}
    last_mtime: dict[str, float] = {}
    last_title: dict[str, str] = {}
    fallback_meta: dict[str, tuple[str, str]] = {}
    history_meta = load_history_metadata()
    last_history_refresh = time.time()

    print(f"StatusPulse AntiGem watcher started -> {ENDPOINT}", flush=True)
    while True:
        now = time.time()
        if now - last_history_refresh > 15:
            history_meta = load_history_metadata()
            last_history_refresh = now

        pattern = os.path.join(BRAIN_DIR, "*", ".system_generated", "logs", "transcript.jsonl")
        for path in glob.glob(pattern):
            try:
                stat = os.stat(path)
            except OSError:
                continue

            if now - stat.st_mtime > ACTIVE_WINDOW_SECS:
                continue

            parts = path.split(os.sep)
            try:
                conv_id = parts[parts.index("brain") + 1]
            except (ValueError, IndexError):
                continue

            prefix = conv_id[:8].lower()
            task_id = f"antigem-{prefix}"

            proj, chat = history_meta.get(prefix, ("", ""))
            if not proj or not chat:
                fb_proj, fb_chat = fallback_meta.get(prefix) or infer_chat_meta_from_transcript(path)
                fallback_meta[prefix] = (fb_proj, fb_chat)
                proj = proj or fb_proj or "AntiGem"
                chat = chat or fb_chat or prefix

            short_chat = chat[:26] + ("…" if len(chat) > 26 else "")
            title = f"{proj} · {short_chat}"
            last_title[task_id] = title

            prev_offset = offsets.get(path, max(0, stat.st_size - 16384))
            if stat.st_size < prev_offset:
                prev_offset = 0

            if stat.st_size == prev_offset:
                prev = last_sent.get(task_id)
                if prev and prev[0] == "running" and (now - last_mtime.get(task_id, stat.st_mtime)) > IDLE_DONE_SECS:
                    sig = ("success", "Completed", 100)
                    last_sent[task_id] = sig
                    post_event(task_id, title, *sig)
                continue

            last_mtime[task_id] = stat.st_mtime

            try:
                with open(path, "r", encoding="utf-8", errors="replace") as f:
                    f.seek(prev_offset)
                    chunk = f.read()
                    offsets[path] = f.tell()
            except OSError:
                continue

            latest_entry = None
            for line in chunk.splitlines():
                line = line.strip()
                if not line:
                    continue
                try:
                    entry = json.loads(line)
                except json.JSONDecodeError:
                    continue
                if entry.get("type") == "USER_INPUT":
                    turn_start_step[task_id] = int(entry.get("step_index", 0))
                if entry.get("type") != "SYSTEM_MESSAGE":
                    latest_entry = entry

            if latest_entry is None:
                continue

            step_idx = int(latest_entry.get("step_index", 0))
            start_idx = turn_start_step.get(task_id, step_idx)
            steps_in_turn = max(0, step_idx - start_idx)

            res = summarize_entry(latest_entry, steps_in_turn)
            if res is None:
                continue
            status, step, progress = res

            # If this transcript hasn't been touched recently on initial scan, treat as completed
            if prev_offset == max(0, stat.st_size - 16384) and (now - stat.st_mtime) > IDLE_DONE_SECS and status == "running":
                status, step, progress = "success", "Completed", 100

            sig = (status, step, progress)
            if last_sent.get(task_id) != sig:
                last_sent[task_id] = sig
                post_event(task_id, title, status, step, progress)

        time.sleep(POLL_INTERVAL)


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        sys.exit(0)
