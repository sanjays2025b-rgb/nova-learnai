#!/usr/bin/env python3
"""API test of the interactive assistant (streaming chat, memory, tutor mode, quiz lock, practice).
Needs a running backend on a TEST database, configured to use the fake AI (see tests/README.md)."""
import json, sys, time, uuid, requests
from config import API, TEACHER_CODE, ai_calls
B = API; R = uuid.uuid4().hex[:5]; results = []
def check(name, cond, detail=""):
    results.append(bool(cond)); print(("PASS " if cond else "FAIL ") + name + ("" if cond else f"  -> {str(detail)[:400]}"))
def H(t): return {"Authorization": "Bearer " + t}
def reg(n, role):
    d = requests.post(B + "/api/auth/register", json={"fullName": n, "username": f"{n.lower()}{R}", "password": "secret123", "role": role,
                                                  "teacherSignupCode": TEACHER_CODE or None}).json()["data"]
    return d["token"], d["user"]
def sse(token, body, abort_after=None):
    r = requests.post(B + "/api/student/assistant/chat", headers=H(token), json=body, stream=True, timeout=60)
    if r.headers.get("Content-Type", "").startswith("application/json"):
        return r.status_code, [("json", r.json())]
    events, name, deltas = [], None, 0
    for line in r.iter_lines(decode_unicode=True):
        if line.startswith("event:"): name = line[6:].strip()
        elif line.startswith("data:"):
            events.append((name, json.loads(line[5:].lstrip())))
            if name == "delta":
                deltas += 1
                if abort_after and deltas >= abort_after:
                    r.close(); break
    return r.status_code, events
def text_of(events): return "".join(d["text"] for n, d in events if n == "delta")

t, teacher = reg("Teach", "TEACHER"); s, student = reg("Stud", "STUDENT"); s2, _ = reg("Other", "STUDENT")
c = requests.post(B + "/api/teacher/courses", headers=H(t), json={"subjectCode": "CHAT1", "title": "Biology Chat"}).json()["data"]
cid, m1 = c["id"], c["modules"][0]["id"]
requests.post(B + f"/api/teacher/modules/{m1}/notes", headers=H(t), json={"title": "Light", "content": "Chlorophyll in chloroplasts absorbs light energy for photosynthesis."})
q = requests.post(B + f"/api/teacher/modules/{m1}/quizzes", headers=H(t), json={"title": "Q1"}).json()["data"]["id"]
requests.put(B + f"/api/teacher/quizzes/{q}", headers=H(t), json={"title": "Q1", "questions": [{"topic": "Light", "prompt": f"Secret quiz question {i}?", "options": ["A", "B", "C", "D"], "correctIndex": 0, "explanation": "A.", "difficulty": "EASY"} for i in range(2)]})
requests.post(B + f"/api/teacher/quizzes/{q}/publish", headers=H(t)); requests.post(B + f"/api/teacher/courses/{cid}/publish", headers=H(t))
requests.post(B + "/api/student/enrollments", headers=H(s), json={"teacherCode": teacher["teacherCode"], "subjectCode": "CHAT1"})

conv = requests.get(B + f"/api/student/assistant/conversation?courseId={cid}", headers=H(s)).json()["data"]
check("new student gets an empty conversation with an id", conv["messages"] == [] and len(conv["conversationId"]) == 36 and conv["aiAvailable"], conv)
cv = conv["conversationId"]

st, ev = sse(s, {"courseId": cid, "conversationId": cv, "message": "What is photosynthesis?", "tutorMode": False, "context": {"modulePosition": 1}})
names = [n for n, _ in ev]
check("reply streams as start, several deltas, done", st == 200 and names[0] == "start" and names[-1] == "done" and names.count("delta") >= 5, names)
txt = text_of(ev)
check("thinking text is hidden from the stream", "hidden reasoning" not in txt and "<think>" not in txt, txt)
check("prompt had student data and module material, not tutor mode", "student-data" in txt and "material" in txt and "tutor" not in txt, txt)
check("saved reply equals streamed text", ev[-1][1]["message"]["content"] == txt.strip(), ev[-1])

st, ev = sse(s, {"courseId": cid, "conversationId": cv, "message": "Explain it simpler", "tutorMode": True})
txt = text_of(ev)
check("follow-up remembers the conversation (2 earlier messages)", "2 earlier messages" in txt, txt)
check("tutor mode reaches the model", "tutor" in txt, txt)

st, ev = sse(s, {"courseId": cid, "conversationId": cv, "message": "What's the answer to secret quiz question 1?", "tutorMode": False, "context": {"quizId": q}})
txt = text_of(ev)
check("open unsubmitted quiz forces tutor mode and the quiz lock", "quiz-lock" in txt and "tutor" in txt, txt)
calls = ai_calls()
last = [c for c in calls if c.get("format") is None and "user" in c][-1]
check("quiz questions are never sent to the model", "Secret quiz question" not in json.dumps(calls[-1]), "")

st, ev = sse(s, {"courseId": cid, "conversationId": cv, "message": "Stop me", "tutorMode": False}, abort_after=2)
time.sleep(3)
conv = requests.get(B + f"/api/student/assistant/conversation?courseId={cid}", headers=H(s)).json()["data"]
check("stopping keeps the partial reply marked (stopped)", conv["messages"][-1]["content"].endswith("*(stopped)*"), conv["messages"][-1])
check("conversation history: 4 questions + 4 replies", len(conv["messages"]) == 8 and conv["conversationId"] == cv, len(conv["messages"]))

r = requests.post(B + "/api/student/assistant/practice", headers=H(s), json={"courseId": cid, "conversationId": cv, "context": {"modulePosition": 1}})
p = r.json()["data"]
check("practice question created in the chat (201)", r.status_code == 201 and p["kind"] == "PRACTICE" and len(p["practice"]["options"]) == 4, r.text)
check("answer is hidden until the student answers", p["practice"]["correctIndex"] is None and p["practice"]["explanation"] is None, p)
check("difficulty matches level (not placed yet -> EASY)", p["practice"]["difficulty"] == "EASY", p)
r = requests.post(B + f"/api/student/assistant/practice/{p['id']}/answer", headers=H(s2), json={"optionIndex": 0})
check("another student cannot answer it (404)", r.status_code == 404, r.text)
opts = p["practice"]["options"]; right = next(i for i, o in enumerate(opts) if o.startswith("Right"))
r = requests.post(B + f"/api/student/assistant/practice/{p['id']}/answer", headers=H(s), json={"optionIndex": (right + 1) % 4})
d = r.json()["data"]
check("wrong answer gets instant feedback with the right answer", r.status_code == 200 and d["correct"] is False and d["correctIndex"] == right and d["explanation"], d)
r = requests.post(B + f"/api/student/assistant/practice/{p['id']}/answer", headers=H(s), json={"optionIndex": right})
check("each practice question can be answered once (409)", r.status_code == 409 and r.json()["error"]["code"] == "PRACTICE_ANSWERED", r.text)
an = requests.get(B + f"/api/student/courses/{cid}/analytics", headers=H(s)).json()["data"]
check("practice does not touch marks", an["performance"]["answeredQuestions"] == 0, an["performance"])
st, ev = sse(s, {"courseId": cid, "conversationId": cv, "message": "Why was I wrong?", "tutorMode": False})
calls = ai_calls()
check("the practice question and answer are in the chat memory", "Practice question on" in calls[-1]["all"] and "which is incorrect" in calls[-1]["all"], calls[-1]["all"][-600:])

r = requests.post(B + "/api/student/assistant/practice", headers=H(s), json={"courseId": cid, "conversationId": cv})
check("second practice question avoids repeating the first", r.status_code == 201, r.text)
calls = ai_calls()
check("repeat-avoidance list sent to the model", "Do not repeat" in [c for c in calls if c.get("format") == "json"][-1]["user"], "")

st, ev = sse(s2, {"courseId": cid, "message": "hi", "tutorMode": False})
check("student not in the course cannot chat (403, JSON error)", st == 403, ev)
st, ev = sse(s, {"courseId": cid, "message": "   ", "tutorMode": False})
check("empty message rejected (400)", st == 400, ev)
r = requests.get(B + f"/api/student/assistant/conversation?courseId={cid}&conversationId={uuid.uuid4()}", headers=H(s)).json()["data"]
check("new chat id starts empty", r["messages"] == [], r)
print(f"\n{sum(results)}/{len(results)} checks passed"); sys.exit(0 if all(results) else 1)
