#!/usr/bin/env python3
"""Replays Saira's in-app chat request exactly (SSE stream, real system prompt, same model
ladder / per-model attempts / timeouts as PooledGeminiProvider). Keys never printed."""
import json, random, re, time, urllib.error, urllib.request

BASE = "https://generativelanguage.googleapis.com/v1beta/models"
MODELS = ["gemini-3.5-flash-lite", "gemini-3.1-flash-lite", "gemini-3-flash-preview",
          "gemini-flash-lite-latest", "gemini-3.5-flash", "gemini-3.1-flash-lite-preview"]
PER_MODEL, MAX_ATTEMPTS, BUDGET, READ_TO = 4, 18, 30.0, 15

src = open("app/src/main/java/com/example/data/ai/SairaPrompts.kt", encoding="utf-8").read()
m = re.search(r'val chatSystemInstruction: String = """(.*?)"""', src, re.S)
SYSTEM = (m.group(1) if m else "You are Saira.").replace("\n|", "\n")
QUESTIONS = ["amake facebook er link dao", "daraz er website link ta dao", "Bangla gaan shunbo, youtube link dao",
             "Dhaka Medical College er website?"]

keys = [l.strip() for l in open("/tmp/pool.txt", encoding="utf-8") if l.strip() and not l.startswith("#")]
keys = list(dict.fromkeys(keys))


def stream(key, model, q):
    body = json.dumps({
        "system_instruction": {"parts": [{"text": SYSTEM}]},
        "contents": [{"role": "user", "parts": [{"text": q}]}],
        "generationConfig": {"maxOutputTokens": 1024, "temperature": 0.7},
    }).encode()
    req = urllib.request.Request(f"{BASE}/{model}:streamGenerateContent?alt=sse&key={key}", data=body, method="POST")
    req.add_header("Content-Type", "application/json")
    t0 = time.time(); ttft = None; text = ""
    try:
        with urllib.request.urlopen(req, timeout=READ_TO) as r:
            for line in r:
                line = line.decode(errors="replace").strip()
                if not line.startswith("data:"):
                    continue
                try:
                    o = json.loads(line[5:].strip())
                    parts = o["candidates"][0]["content"]["parts"]
                    t = "".join(p.get("text", "") for p in parts)
                except Exception:
                    t = ""
                if t:
                    ttft = ttft or time.time() - t0
                    text += t
    except urllib.error.HTTPError as e:
        raw = e.read().decode(errors="replace")
        kind = "Q" if (e.code == 429 or "quota" in raw.lower()) else f"H{e.code}"
        return kind, time.time() - t0, None, raw[:90].replace("\n", " ")
    except Exception as e:
        return "NET", time.time() - t0, ttft, type(e).__name__
    if not text:
        return "EMPTY", time.time() - t0, None, ""
    return "OK", time.time() - t0, ttft, text[:220].replace("\n", " ")


lines = [f"chat-probe keys={len(keys)} system_chars={len(SYSTEM)}"]
for q in QUESTIONS:
    random.shuffle(keys)
    started = time.time(); attempts = 0; trail = []; result = "FAIL"
    for model in MODELS:
        tried = 0; transient = 0
        for key in keys:
            if tried >= PER_MODEL:
                break
            if attempts >= MAX_ATTEMPTS or time.time() - started > BUDGET:
                break
            tried += 1; attempts += 1
            kind, dt, ttft, info = stream(key, model, q)
            trail.append(f"{model.replace('gemini-','')}:{kind}:{dt:.1f}s")
            if kind == "OK":
                result = f"OK model={model} ttft={ttft:.1f}s total={dt:.1f}s ans='{info}'"
                break
            if kind in ("NET", "EMPTY") or kind.startswith("H5"):
                transient += 1
                if transient >= 2:
                    break
            if kind.startswith("H4") and kind != "H429":
                trail.append(info)
        if result != "FAIL" or attempts >= MAX_ATTEMPTS or time.time() - started > BUDGET:
            break
    lines.append(f"Q='{q[:30]}' -> {result} after {attempts} tries {time.time()-started:.1f}s :: {' '.join(trail[-10:])}")
print("::notice::" + " ;; ".join(lines))
