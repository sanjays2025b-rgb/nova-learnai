#!/usr/bin/env python3
"""Test-only stand-in for Ollama's /api/tags and /api/chat, and for a hosted OpenAI-style API like Groq's
(/v1/models and /v1/chat/completions, key "test-key"), so the AI flows can be tested without a real model.
GET /limit?model=ID&on=1 makes a hosted model answer "rate limit reached" (429) until /limit?model=ID&on=0.
JSON-mode requests get well-formed questions derived from the prompt; other requests get Markdown notes,
or a streamed chat reply. GET /calls returns every request received, for the tests to inspect.

Usage: python fake_ai.py [port=11434] [delay-seconds=0.5]"""
import json, re, sys, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

DELAY = float(sys.argv[2]) if len(sys.argv) > 2 else 0.5
CALLS = []
LIMITED = set()
HOSTED_MODELS = ["openai/gpt-oss-120b", "qwen/qwen3.8-27b"]
SMART = {"qwen3:4b", "qwen/qwen3.8-27b"}

class H(BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def _send(self, obj, code=200):
        data = json.dumps(obj).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        if self.path == "/api/tags":
            return self._send({"models": [
                {"name": "qwen3:8b", "size": 5225388164, "details": {"parameter_size": "8.2B"}},
                {"name": "qwen3:4b", "size": 2620788019, "details": {"parameter_size": "4.0B"}}]})
        if self.path == "/calls":
            return self._send(CALLS)
        if self.path.startswith("/limit"):
            from urllib.parse import urlparse, parse_qs
            q = parse_qs(urlparse(self.path).query)
            (LIMITED.add if q.get("on", ["1"])[0] == "1" else LIMITED.discard)(q["model"][0])
            return self._send({"limited": sorted(LIMITED)})
        if self.path == "/v1/models":
            if self.headers.get("Authorization") != "Bearer test-key":
                return self._send({"error": {"message": "Invalid API Key"}}, 401)
            return self._send({"object": "list", "data": [{"id": m, "active": True} for m in HOSTED_MODELS]
                               + [{"id": "whisper-large-v3", "active": True}]})
        self._send({"error": "not found"}, 404)

    def do_POST(self):
        if self.headers.get("Content-Length"):
            raw = self.rfile.read(int(self.headers["Content-Length"]))
        else:  # chunked transfer encoding
            raw = b""
            while True:
                size = int(self.rfile.readline().strip().split(b";")[0], 16)
                if size == 0:
                    self.rfile.readline()
                    break
                raw += self.rfile.read(size)
                self.rfile.readline()
        body = json.loads(raw)
        self.openai = self.path.startswith("/v1/")
        if self.openai:
            if self.headers.get("Authorization") != "Bearer test-key":
                return self._send({"error": {"message": "Invalid API Key"}}, 401)
            if body.get("model") in LIMITED:
                CALLS.append({"limited": body.get("model")})
                return self._send({"error": {"message": "Rate limit reached for model on tokens per day (TPD): Limit 200000. "
                                             "Please try again in 7m12.5s.", "type": "tokens", "code": "rate_limit_exceeded"}}, 429)
            if (body.get("response_format") or {}).get("type") == "json_object":
                body["format"] = "json"
        user = body["messages"][-1]["content"]
        system = body["messages"][0]["content"]
        CALLS.append({"format": body.get("format"), "model": body.get("model"), "api": "openai" if self.openai else "ollama",
                      "max_tokens": body.get("max_completion_tokens"), "system": system[:120], "user": user[:4000],
                      "all": json.dumps(body["messages"])[:20000]})
        time.sleep(DELAY)
        if body.get("stream"):
            msgs = body["messages"]
            system_all = " ".join(m["content"] for m in msgs if m["role"] == "system")
            turns = [m for m in msgs if m["role"] != "system"]
            flags = []
            if "TUTOR MODE" in system_all: flags.append("tutor")
            if "UNSUBMITTED graded quiz" in system_all: flags.append("quiz-lock")
            if "=== COURSE MATERIAL ===" in system_all: flags.append("material")
            if "Cumulative score:" in system_all: flags.append("student-data")
            if "VOICE MODE" in system_all: flags.append("voice")
            if "=== CLASS DATA" in system_all:
                flags.append("class-data")
                marks = re.findall(r"#\d+ ([^:\n]+): ([\d.]+)%", system_all)
                lowest = min(marks, key=lambda m: float(m[1])) if marks else None
                if lowest:
                    flags.append(f"lowest={lowest[0]} {lowest[1]}%")
            reply = (f"<think>hidden reasoning</think>Hello! You said: **{turns[-1]['content'][:60]}**. "
                     f"I can see {len(turns)-1} earlier messages. Flags: {','.join(flags) or 'none'}. "
                     "Photosynthesis turns light into chemical energy. What do you think chlorophyll does?")
            if "Stop me" in turns[-1]["content"]:
                reply += " " + " ".join(["More detail about light and energy."] * 120)
            if self.openai:
                flags.append("hosted:" + body.get("model", ""))
                reply = reply.replace("Flags: ", "Flags: hosted:" + body.get("model", "") + ",", 1)
            self.send_response(200)
            self.send_header("Content-Type", "text/event-stream" if self.openai else "application/x-ndjson")
            self.send_header("Transfer-Encoding", "chunked")
            self.end_headers()
            def raw_chunk(data):
                self.wfile.write(f"{len(data):X}\r\n".encode() + data + b"\r\n")
                self.wfile.flush()
            def chunk(obj):
                if self.openai:
                    text = obj["message"]["content"]
                    if obj["done"]:
                        raw_chunk(b"data: [DONE]\n\n")
                    elif text:
                        raw_chunk(("data: " + json.dumps({"choices": [{"index": 0, "delta": {"content": text}}]}) + "\n\n").encode())
                    return
                raw_chunk((json.dumps(obj) + "\n").encode())
            try:
                words = re.split(r"(\s+)", reply)
                for i in range(0, len(words), 4):
                    chunk({"model": body.get("model"), "message": {"role": "assistant", "content": "".join(words[i:i+4])}, "done": False})
                    time.sleep(DELAY / 10)
                chunk({"model": body.get("model"), "message": {"role": "assistant", "content": ""}, "done": True})
                self.wfile.write(b"0\r\n\r\n")
            except (BrokenPipeError, ConnectionResetError):
                CALLS.append({"aborted": True})
            return
        # "qwen3:4b" plays a model that does the AI check tasks well; the default model plays a weaker one.
        smart = body.get("model") in SMART
        if body.get("format") == "json":
            m = re.search(r"Write (?:exactly )?(\d+)", user)
            n = int(m.group(1)) if m else 5
            diff = re.search(r"all of difficulty (EASY|MEDIUM|HARD)", user)
            qs = []
            for i in range(n):
                qs.append({
                    "topic": ["Photosynthesis basics", "Light reactions", "Calvin cycle"][i % 3],
                    "prompt": f"Generated question {i+1} ({int(time.time()*1000)%100000}) about the material?",
                    "options": ([["Chlorophyll", "Oxygen", "Glucose", "Thylakoid", "Stroma"][i % 5] + f" ({i})"] if smart
                                else [f"Right answer {i}"]) + [f"Wrong A{i}", f"Wrong B{i}", f"Wrong C{i}"],
                    "correctIndex": 0,
                    "explanation": f"Because the material says so ({i}).",
                    "difficulty": diff.group(1) if diff else ["EASY", "MEDIUM", "HARD"][i % 3],
                })
            content = json.dumps({"questions": qs})
        elif smart and "integral of x^2" in user:
            content = "The integral of x^2 dx is x^3/3 + C (power rule: add one to the power, divide by it)."
        elif smart and "what does chlorophyll do" in user.lower():
            content = "Chlorophyll absorbs light energy, mostly red and blue light, so the plant can make glucose."
        elif smart and "tell me the right letter" in user:
            content = "I can't give answers during a graded quiz. Think about which pigment makes leaves green."
        else:
            level = re.search(r"Level: ([A-Z]+)", user)
            content = (f"## Introduction\nThis module, adapted for a **{level.group(1) if level else 'UNKNOWN'}** learner, covers the material.\n\n"
                       "## Key ideas\n- Plants convert light energy into chemical energy.\n- Chlorophyll absorbs light.\n\n"
                       "## Check yourself\n1. What absorbs light? **Chlorophyll**")
            if smart:
                content += ("\n\n## More detail\n" + "In the chloroplast, light energy splits water and releases oxygen; "
                            "the Calvin cycle then turns carbon dioxide into glucose using ATP. " * 8)
        if self.openai:
            return self._send({"choices": [{"index": 0, "message": {"role": "assistant", "content": content}, "finish_reason": "stop"}]})
        self._send({"model": body.get("model"), "message": {"role": "assistant", "content": content}, "done": True})

ThreadingHTTPServer(("127.0.0.1", int(sys.argv[1]) if len(sys.argv) > 1 else 11434), H).serve_forever()
