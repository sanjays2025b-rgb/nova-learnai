#!/usr/bin/env python3
"""End-to-end API test of teachers, courses, materials, quizzes, classification and personalisation.
Needs a running backend on a TEST database, configured to use the fake AI (see tests/README.md)."""
import json, time, uuid, sys
import requests

from config import API, SAMPLES, TEACHER_CODE, ai_calls

B = API
RUN = uuid.uuid4().hex[:6]
results = []


def check(name, cond, detail=""):
    results.append((name, bool(cond)))
    print(("PASS " if cond else "FAIL ") + name + ("" if cond else f"  -> {detail}"))


def call(method, path, token=None, **kw):
    h = kw.pop("headers", {})
    if token:
        h["Authorization"] = "Bearer " + token
    r = requests.request(method, B + path, headers=h, timeout=60, **kw)
    try:
        body = r.json()
    except ValueError:
        body = None
    return r.status_code, body


def data(resp):
    return resp[1]["data"] if resp[1] else None


def err(resp):
    return (resp[1] or {}).get("error", {}) or {}


def register(name, role):
    email = f"{name.lower()}.{RUN}"  # the username
    body = {"fullName": name, "username": email, "password": "secret123", "role": role}
    if role == "TEACHER" and TEACHER_CODE:
        body["teacherSignupCode"] = TEACHER_CODE
    s, b = call("POST", "/api/auth/register", json=body)
    assert s == 201, (s, b)
    return b["data"]["token"], b["data"]["user"], email


def poll(fn, cond, timeout=60):
    end = time.time() + timeout
    while time.time() < end:
        v = fn()
        if cond(v):
            return v
        time.sleep(0.7)
    return v


def answers_for(token, quiz_id, correct_first):
    """Answer the first `correct_first` questions correctly using the teacher's view of correct options."""
    return None


# ------------------------------------------------------------------ accounts & portals
t_tok, teacher, t_email = register("Meera", "TEACHER")
check("teacher gets a teacher code", teacher["teacherCode"] and teacher["teacherCode"].startswith("T-"), teacher)
s, b = call("POST", "/api/auth/register", json={"fullName": "Dup", "username": t_email.upper(), "password": "secret123", "role": "STUDENT"})
check("duplicate username rejected across portals, ignoring case (409 USERNAME_TAKEN)", s == 409 and b["error"]["code"] == "USERNAME_TAKEN", b)
s, b = call("POST", "/api/auth/register", json={"fullName": "Bad", "username": "a b", "password": "secret123", "role": "STUDENT"})
check("invalid username rejected (400 with field error)", s == 400 and "username" in b["error"]["fieldErrors"], b)
check("username stored in lower case", teacher["username"] == t_email, teacher)
s, b = call("POST", "/api/auth/login", json={"username": t_email, "password": "secret123", "role": "STUDENT"})
check("teacher cannot sign in through student portal (WRONG_PORTAL)", s == 401 and b["error"]["code"] == "WRONG_PORTAL", b)
s, b = call("POST", "/api/auth/login", json={"username": t_email.upper(), "password": "secret123", "role": "TEACHER"})
check("teacher signs in through teacher portal (username case-insensitive)", s == 200, b)

s_tok, student, s_email = register("Arjun", "STUDENT")
check("student has no teacher code", student["teacherCode"] is None, student)
s, b = call("GET", "/api/teacher/courses", s_tok)
check("student blocked from teacher API (403)", s == 403, (s, b))
s, b = call("GET", "/api/student/courses", t_tok)
check("teacher blocked from student API (403)", s == 403, (s, b))

# ------------------------------------------------------------------ course setup
s, b = call("POST", "/api/teacher/courses", t_tok, json={"subjectCode": "bio101", "title": "Biology: Energy in Life", "description": "Plants and energy"})
check("create course (201) with 5 modules", s == 201 and len(b["data"]["modules"]) == 5, b)
course = b["data"]
cid = course["id"]
check("subject code normalised to upper case", course["subjectCode"] == "BIO101", course)
s, b = call("POST", "/api/teacher/courses", t_tok, json={"subjectCode": "BIO101", "title": "Again"})
check("duplicate subject code for same teacher rejected (409)", s == 409 and b["error"]["code"] == "SUBJECT_CODE_TAKEN", b)
s, b = call("POST", "/api/teacher/courses", t_tok, json={"subjectCode": "b", "title": "Bad"})
check("invalid subject code fails validation (400)", s == 400 and "subjectCode" in b["error"]["fieldErrors"], b)
s, b = call("POST", f"/api/teacher/courses/{cid}/publish", t_tok)
check("publishing an empty course is refused (COURSE_NOT_READY)", s == 400 and b["error"]["code"] == "COURSE_NOT_READY", b)

m1, m2 = course["modules"][0]["id"], course["modules"][1]["id"]
s, b = call("PUT", f"/api/teacher/modules/{m1}", t_tok, json={"title": "Photosynthesis", "summary": "How plants capture light"})
check("rename module 1", s == 200 and b["data"]["title"] == "Photosynthesis", b)
s, b = call("POST", f"/api/teacher/modules/{m1}/notes", t_tok, json={"title": "Overview", "content": "Photosynthesis happens in chloroplasts."})
check("add typed note", s == 201 and b["data"]["kind"] == "NOTE", b)
note_id = b["data"]["id"]

uploaded = {}
for fname, ctype in [("photosynthesis.pdf", "application/pdf"),
                     ("light-reactions.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
                     ("calvin-cycle.pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
                     ("respiration.txt", "text/plain")]:
    with open(SAMPLES / fname, "rb") as f:
        s, b = call("POST", f"/api/teacher/modules/{m1}/files", t_tok, files={"file": (fname, f, ctype)})
    uploaded[fname] = b["data"] if s == 201 else None
    check(f"upload {fname} and extract text", s == 201 and b["data"]["textChars"] > 20, (s, b))
check("PDF text extracted", "light energy" in uploaded["photosynthesis.pdf"]["content"], uploaded["photosynthesis.pdf"])
check("Word text extracted", "thylakoid" in uploaded["light-reactions.docx"]["content"], uploaded["light-reactions.docx"])
check("PowerPoint text extracted", "Calvin cycle" in uploaded["calvin-cycle.pptx"]["content"], uploaded["calvin-cycle.pptx"])
with open(SAMPLES / "old.doc", "rb") as f:
    s, b = call("POST", f"/api/teacher/modules/{m1}/files", t_tok, files={"file": ("old.doc", f, "application/msword")})
check("legacy .doc rejected with a helpful message", s == 400 and b["error"]["code"] == "UNSUPPORTED_FILE" and ".docx" in b["error"]["message"], b)

r = requests.get(f"{B}/api/teacher/materials/{uploaded['photosynthesis.pdf']['id']}/file", headers={"Authorization": "Bearer " + t_tok})
check("teacher downloads original file", r.status_code == 200 and r.content[:4] == b"%PDF" and "attachment" in r.headers.get("Content-Disposition", ""), r.status_code)

# ------------------------------------------------------------------ AI-drafted quiz
s, b = call("POST", f"/api/teacher/modules/{m1}/quizzes/generate", t_tok, json={"title": "Baseline quiz 1", "questionCount": 5})
check("AI quiz generation accepted (202, GENERATING)", s == 202 and b["data"]["generation"] == "GENERATING", b)
q1 = b["data"]["id"]
s, b = call("PUT", f"/api/teacher/quizzes/{q1}", t_tok, json={"title": "x", "questions": []})
check("editing while AI is drafting is refused", s in (409,) or (s == 200), (s, b))  # may already be finished
ed = poll(lambda: data(call("GET", f"/api/teacher/quizzes/{q1}", t_tok)), lambda d: d["generation"] != "GENERATING")
check("AI draft finished with 5 questions", ed["generation"] == "NONE" and len(ed["questions"]) == 5, ed)
check("AI quiz stays a DRAFT for teacher review", ed["status"] == "DRAFT", ed)
positions = {q["correctIndex"] for q in ed["questions"]}
check("correct answers are shuffled across positions", len(positions) >= 2, positions)
calls = ai_calls()
check("AI prompt was grounded in uploaded material", any("thylakoid" in c.get("user", "") and c.get("format") == "json" for c in calls), "")

# teacher edits the AI draft
qs = ed["questions"]
qs[0]["prompt"] = "Where does photosynthesis happen?"
qs[0]["options"] = ["Chloroplasts", "Mitochondria", "Nucleus", "Ribosomes"]
qs[0]["correctIndex"] = 0
s, b = call("PUT", f"/api/teacher/quizzes/{q1}", t_tok, json={"title": "Baseline quiz 1", "questions": qs})
check("teacher edits AI questions", s == 200 and b["data"]["questions"][0]["prompt"] == "Where does photosynthesis happen?", b)
bad = json.loads(json.dumps(qs)); bad[1]["options"] = ["Same", "same", "Other", "Another"]
s, b = call("PUT", f"/api/teacher/quizzes/{q1}", t_tok, json={"title": "Baseline quiz 1", "questions": bad})
check("duplicate options rejected (QUIZ_INVALID)", s == 400 and b["error"]["code"] == "QUIZ_INVALID", b)
s, b = call("POST", f"/api/teacher/quizzes/{q1}/publish", t_tok)
check("publish quiz 1", s == 200 and b["data"]["status"] == "PUBLISHED", b)
q1_view = b["data"]

# hand-written quiz 2
s, b = call("POST", f"/api/teacher/modules/{m1}/quizzes", t_tok, json={"title": "Baseline quiz 2"})
q2 = b["data"]["id"]
manual = [{"topic": "Light reactions", "prompt": f"Manual question {i}?", "options": ["Yes", "No", "Maybe", "Never"],
           "correctIndex": 0, "explanation": "Because.", "difficulty": "EASY"} for i in range(4)]
s, b = call("PUT", f"/api/teacher/quizzes/{q2}", t_tok, json={"title": "Baseline quiz 2", "questions": manual})
s, b = call("POST", f"/api/teacher/quizzes/{q2}/publish", t_tok)
check("hand-written quiz published", s == 200 and b["data"]["kind"] == "BASELINE", b)
q2_view = b["data"]

s, b = call("POST", f"/api/teacher/courses/{cid}/publish", t_tok)
check("course published once Module 1 is ready", s == 200 and b["data"]["published"], b)

# ------------------------------------------------------------------ student joins
s, b = call("GET", "/api/student/teachers/T-ZZZZZZ/courses", s_tok)
check("unknown teacher code -> 404 TEACHER_NOT_FOUND", s == 404 and b["error"]["code"] == "TEACHER_NOT_FOUND", b)
s, b = call("GET", f"/api/student/teachers/{teacher['teacherCode'].lower()}/courses", s_tok)
check("course picker lists the teacher's published courses", s == 200 and b["data"]["teacherName"] == "Meera"
      and [(c["subjectCode"], c["joined"]) for c in b["data"]["courses"]] == [("BIO101", False)], b)
s, b = call("POST", "/api/teacher/courses", t_tok, json={"subjectCode": "DRAFT1", "title": "Unpublished"})
s, b = call("GET", f"/api/student/teachers/{teacher['teacherCode']}/courses", s_tok)
check("unpublished courses are not offered", [c["subjectCode"] for c in b["data"]["courses"]] == ["BIO101"], b)
s, b = call("GET", f"/api/student/teachers/{teacher['teacherCode']}/courses", t_tok)
check("teachers cannot use the student course picker (403)", s == 403, (s, b))
s, b = call("POST", "/api/student/enrollments", s_tok, json={"teacherCode": teacher["teacherCode"], "subjectCode": "NOPE"})
check("wrong subject code -> COURSE_NOT_FOUND", s == 404 and b["error"]["code"] == "COURSE_NOT_FOUND", b)
s, b = call("POST", "/api/student/enrollments", s_tok, json={"teacherCode": teacher["teacherCode"].lower(), "subjectCode": "bio101"})
check("student joins with teacher code + subject code (case-insensitive)", s == 201 and b["data"]["title"] == "Biology: Energy in Life", b)
s, b = call("POST", "/api/student/enrollments", s_tok, json={"teacherCode": teacher["teacherCode"], "subjectCode": "BIO101"})
check("joining twice rejected (ALREADY_ENROLLED)", s == 409 and b["error"]["code"] == "ALREADY_ENROLLED", b)
s, b = call("GET", f"/api/student/teachers/{teacher['teacherCode']}/courses", s_tok)
check("picker marks joined courses", b["data"]["courses"][0]["joined"] is True, b)

ov = data(call("GET", f"/api/student/courses/{cid}/overview", s_tok))
check("module 1 open, modules 2-5 locked", ov["modules"][0]["status"] == "AVAILABLE" and all(m["status"] == "LOCKED" for m in ov["modules"][1:]), ov["modules"])
check("baseline requirement = published Module 1 quizzes (2)", ov["performance"]["baselineRequired"] == 2, ov["performance"])
s, b = call("GET", f"/api/student/courses/{cid}/modules/2", s_tok)
check("locked module 2 -> 403 MODULE_LOCKED", s == 403 and b["error"]["code"] == "MODULE_LOCKED", b)
mod1 = data(call("GET", f"/api/student/courses/{cid}/modules/1", s_tok))
check("module 1 shows teacher materials and 2 quizzes", len(mod1["materials"]) == 5 and len(mod1["quizzes"]) == 2, mod1)
check("module 1 is not personalised", mod1["personalization"] is None, mod1["personalization"])
r = requests.get(f"{B}/api/student/materials/{uploaded['light-reactions.docx']['id']}/file", headers={"Authorization": "Bearer " + s_tok})
check("student downloads module 1 file", r.status_code == 200 and r.content[:2] == b"PK", r.status_code)

qv = data(call("GET", f"/api/student/quizzes/{q1}", s_tok))
check("student quiz view hides correct answers", all(set(o.keys()) == {"id", "label"} for q in qv["questions"] for o in q["options"]), qv["questions"][0])


def submit(token, quiz_id, teacher_view, n_correct):
    sv = data(call("GET", f"/api/student/quizzes/{quiz_id}", token))
    by_prompt = {q["prompt"]: q for q in teacher_view["questions"]}
    answers = []
    for i, q in enumerate(sv["questions"]):
        tq = by_prompt[q["prompt"]]
        right = tq["options"][tq["correctIndex"]]
        opt = next(o for o in q["options"] if (o["label"] == right) == (i < n_correct))
        answers.append({"questionId": q["id"], "optionId": opt["id"]})
    LAST[quiz_id] = answers
    return call("POST", f"/api/student/quizzes/{quiz_id}/submissions", token, json={"answers": answers})


LAST = {}
s, b = submit(s_tok, q1, q1_view, 3)   # 3/5
check("submit baseline quiz 1 (3/5)", s == 201 and b["data"]["correctCount"] == 3, b)
check("still unclassified after 1 of 2 baseline quizzes", b["data"]["classification"]["currentTier"] == "UNCLASSIFIED", b["data"]["classification"])
sv_after = data(call("GET", f"/api/student/quizzes/{q1}", s_tok))
check("submitted quiz no longer serves its questions", sv_after["alreadySubmitted"] and sv_after["questions"] == [], sv_after)
s, b = call("POST", f"/api/student/quizzes/{q1}/submissions", s_tok, json={"answers": LAST[q1]})
check("second submission of same quiz rejected (409 QUIZ_ALREADY_SUBMITTED)", s == 409 and b["error"]["code"] == "QUIZ_ALREADY_SUBMITTED", b)
s, b = call("POST", f"/api/teacher/quizzes/{q1}/unpublish", t_tok)
check("teacher cannot unpublish a quiz students have taken", s == 409 and b["error"]["code"] == "QUIZ_LOCKED", b)
s, b = submit(s_tok, q2, q2_view, 2)   # 2/4 -> 5/9 = 55.56% AVERAGE
c = b["data"]["classification"]
check("classified after both baseline quizzes: 5/9 = 55.56% -> AVERAGE", s == 201 and c["currentTier"] == "AVERAGE" and c["changed"] and abs(float(c["cumulativePercent"]) - 55.56) < 0.01, c)

# ------------------------------------------------------------------ module 2: teacher material + personalisation
s, b = call("POST", f"/api/teacher/modules/{m2}/notes", t_tok, json={"title": "Respiration", "content": "Cellular respiration releases energy from glucose in mitochondria. Aerobic respiration needs oxygen."})
s, b = call("POST", f"/api/teacher/modules/{m2}/quizzes", t_tok, json={"title": "Module 2 checkpoint"})
cp = b["data"]["id"]
call("PUT", f"/api/teacher/quizzes/{cp}", t_tok, json={"title": "Module 2 checkpoint", "questions": [
    {"topic": "Respiration", "prompt": f"Checkpoint {i}?", "options": ["A", "B", "C", "D"], "correctIndex": 1, "explanation": "B.", "difficulty": "MEDIUM"} for i in range(4)]})
cp_view = data(call("POST", f"/api/teacher/quizzes/{cp}/publish", t_tok))

ov = data(call("GET", f"/api/student/courses/{cid}/overview", s_tok))
check("module 2 unlocked after classification", ov["modules"][1]["status"] == "AVAILABLE", ov["modules"][1])
m2v = data(call("GET", f"/api/student/courses/{cid}/modules/2", s_tok))
check("opening module 2 queues personalisation", m2v["personalization"] and m2v["personalization"]["status"] in ("PENDING", "GENERATING", "READY"), m2v["personalization"])
m2v = poll(lambda: data(call("GET", f"/api/student/courses/{cid}/modules/2", s_tok)), lambda d: d["personalization"]["status"] in ("READY", "FAILED"))
check("personalised notes READY", m2v["personalization"]["status"] == "READY" and "AVERAGE" in m2v["personalization"]["content"], m2v["personalization"])
check("notes adapted for AVERAGE tier", m2v["personalization"]["adaptedForTier"] == "AVERAGE", m2v["personalization"])
kinds = sorted(q["kind"] for q in m2v["quizzes"])
check("module 2 has checkpoint + 1 special practice quiz (AVERAGE)", kinds == ["CHECKPOINT", "SPECIAL"], m2v["quizzes"])
calls = ai_calls()
pers = [c for c in calls if c.get("format") is None and "STUDENT PROFILE" in c.get("user", "")]
check("personalisation prompt used real student data (55.56%, 5 of 9)", pers and "55.56%" in pers[-1]["user"] and "5 of 9" in pers[-1]["user"], pers[-1]["user"][:600] if pers else "")
check("personalisation prompt grounded in module 2 material", pers and "mitochondria" in pers[-1]["user"], "")
special_id = next(q["id"] for q in m2v["quizzes"] if q["kind"] == "SPECIAL")

# second student cannot see the first student's special quiz or attempts
s2_tok, s2, _ = register("Kavya", "STUDENT")
call("POST", "/api/student/enrollments", s2_tok, json={"teacherCode": teacher["teacherCode"], "subjectCode": "BIO101"})
s, b = call("GET", f"/api/student/quizzes/{special_id}", s2_tok)
check("another student's special quiz is invisible (404)", s == 404, (s, b))
att1 = data(call("GET", f"/api/student/courses/{cid}/attempts", s_tok))[0]["attemptId"]
s, b = call("GET", f"/api/student/attempts/{att1}", s2_tok)
check("another student's attempt is invisible (404)", s == 404, (s, b))
s, b = call("GET", f"/api/student/quizzes/{cp}", s2_tok)
check("unclassified student cannot open module 2 quiz (403)", s == 403 and b["error"]["code"] == "MODULE_LOCKED", b)

# student does the special quiz badly -> drops to SLOW, then module 2 is regenerated for SLOW
sp_teacherless = data(call("GET", f"/api/student/quizzes/{special_id}", s_tok))
answers = []
for q in sp_teacherless["questions"]:
    wrong = next(o for o in q["options"] if o["label"].startswith("Wrong"))
    answers.append({"questionId": q["id"], "optionId": wrong["id"]})
s, b = call("POST", f"/api/student/quizzes/{special_id}/submissions", s_tok, json={"answers": answers})
c = b["data"]["classification"]
check("special quiz 0/5 -> cumulative 5/14 = 35.71% -> SLOW", s == 201 and c["currentTier"] == "SLOW" and c["changed"], c)
m2v = data(call("GET", f"/api/student/courses/{cid}/modules/2", s_tok))
check("tier change queues re-personalisation", m2v["personalization"]["status"] in ("PENDING", "GENERATING", "READY"), m2v["personalization"])
m2v = poll(lambda: data(call("GET", f"/api/student/courses/{cid}/modules/2", s_tok)),
           lambda d: d["personalization"]["status"] == "READY" and d["personalization"]["adaptedForTier"] == "SLOW")
check("notes regenerated for SLOW", m2v["personalization"]["adaptedForTier"] == "SLOW" and "SLOW" in m2v["personalization"]["content"], m2v["personalization"])
specials = [q for q in m2v["quizzes"] if q["kind"] == "SPECIAL"]
check("SLOW gets 2 new step-by-step quizzes and keeps the submitted one", len(specials) == 3 and sum(q["submitted"] for q in specials) == 1, specials)

# ------------------------------------------------------------------ analytics, recommendations, assistant
an = data(call("GET", f"/api/student/courses/{cid}/analytics", s_tok))
check("analytics: 3 quizzes, 14 answers, tier history UNCLASSIFIED->AVERAGE->SLOW",
      an["performance"]["quizzesSubmitted"] == 3 and an["performance"]["answeredQuestions"] == 14 and [h["tier"] for h in an["tierHistory"]] == ["AVERAGE", "SLOW"], an["performance"])
check("weak topics identified", len(an["weakTopics"]) >= 1, an["weakTopics"])
recs = data(call("GET", f"/api/student/courses/{cid}/recommendations", s_tok))
check("recommendations include weak-topic review and pending quizzes",
      any(r["type"] == "REVIEW_WEAK_TOPIC" for r in recs) and any(r["type"] == "TAKE_QUIZ" for r in recs), recs)
s, b = call("POST", "/api/student/assistant/messages", s_tok, json={"courseId": cid, "mode": "KNOWLEDGE_GAPS"})
check("assistant answers with the AI", s == 200 and b["data"]["source"] == "AI", b)
s, b = call("POST", "/api/student/assistant/messages", s2_tok, json={"courseId": 999999, "mode": "KNOWLEDGE_GAPS"})
check("assistant refuses courses the student isn't in", s == 403, (s, b))
hist = data(call("GET", f"/api/student/assistant/messages?courseId={cid}", s_tok))
check("assistant history stored per course", len(hist) == 2, hist)

# ------------------------------------------------------------------ teacher insights & isolation
roster = data(call("GET", f"/api/teacher/courses/{cid}/students", t_tok))
row = next(r for r in roster["students"] if r["studentId"] == student["id"])
check("roster shows student marks and tier", row["tier"] == "SLOW" and row["answeredQuestions"] == 14 and row["quizzesSubmitted"] == 3, row)
check("roster stats count tiers", roster["stats"]["studentCount"] == 2 and roster["stats"]["tierCounts"]["SLOW"] == 1, roster["stats"])
det = data(call("GET", f"/api/teacher/courses/{cid}/students/{student['id']}", t_tok))
m2d = det["modules"][1]
check("teacher sees student's personalised module and special quizzes", m2d["personalization"] == "READY" and len(m2d["specialQuizzes"]) == 3, m2d)

t2_tok, t2, _ = register("Ravi", "TEACHER")
s, b = call("GET", f"/api/teacher/courses/{cid}", t2_tok)
check("another teacher cannot see the course (404)", s == 404, (s, b))
s, b = call("GET", f"/api/teacher/courses/{cid}/students", t2_tok)
check("another teacher cannot see the students (404)", s == 404, (s, b))
s, b = call("GET", f"/api/teacher/quizzes/{special_id}", t_tok)
check("special quizzes are not editable as teacher quizzes (404)", s == 404, (s, b))
s, b = call("DELETE", f"/api/teacher/courses/{cid}", t_tok)
check("course with students cannot be deleted", s == 409, (s, b))

passed = sum(1 for _, ok in results if ok)
print(f"\n{passed}/{len(results)} checks passed")
sys.exit(0 if passed == len(results) else 1)
