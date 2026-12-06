#!/usr/bin/env python3
"""API test of the teacher marks portal (overview + gradebook) with a class whose marks are known in advance.
Needs a running backend on a TEST database, configured to use the fake AI (see tests/README.md)."""
import sys
from helpers import call, register, seed_marks_class

results = []


def check(name, cond, detail=''):
    results.append(bool(cond))
    print(('PASS ' if cond else 'FAIL ') + name + ('' if cond else f'  -> {str(detail)[:500]}'))


c = seed_marks_class()
t, cid, q1, q2, draft, students = c['teacher_token'], c['course_id'], c['q1'], c['q2'], c['draft'], c['students']
check('course with known marks created', bool(cid))

# ---- gradebook
s, b = call('GET', f'/api/teacher/courses/{cid}/gradebook', t)
check('gradebook loads', s == 200, b)
g = b['data']
rows = {r['fullName'].split()[0]: r for r in g['students']}
check('columns are the published teacher quizzes in module order (no draft, no AI quizzes)',
      [c['quizId'] for c in g['columns']] == [q1, q2] and draft not in [c['quizId'] for c in g['columns']], g['columns'])
check('Ann: 100% and 50%, cumulative 5/6 = 83.33%',
      float(rows['Ann']['grades'][str(q1)]['percent']) == 100 and float(rows['Ann']['grades'][str(q2)]['percent']) == 50
      and float(rows['Ann']['cumulativePercent']) == 83.33 and rows['Ann']['correctAnswers'] == 5, rows['Ann'])
check('levels from Module 1: Ann TOP, Ben AVERAGE, Cal SLOW, Dee UNCLASSIFIED',
      [rows[n]['tier'] for n in ['Ann', 'Ben', 'Cal', 'Dee']] == ['TOP', 'AVERAGE', 'SLOW', 'UNCLASSIFIED'], rows)
check('ranks 1, 2, 3 and none for Dee', [rows[n]['rank'] for n in ['Ann', 'Ben', 'Cal', 'Dee']] == [1, 2, 3, None], rows)
check('Dee has no marks', rows['Dee']['grades'] == {} and rows['Dee']['cumulativePercent'] is None, rows['Dee'])
check('module marks: Ann M1 100%, M2 50%, M3 none',
      [m['percent'] and float(m['percent']) for m in rows['Ann']['modules'][:3]] == [100, 50, None], rows['Ann']['modules'])
st = g['stats']
check('class stats: 4 students, pooled average 8/14 = 57.14%, median 50%, 4 submissions',
      st['studentCount'] == 4 and float(st['averagePercent']) == 57.14 and float(st['medianPercent']) == 50
      and st['quizzesSubmitted'] == 4, st)
check('distribution: one each in 20s, 50s and 80s', st['histogram'] == [0, 0, 1, 0, 0, 1, 0, 0, 1, 0], st['histogram'])
check('tier counts', st['tierCounts'] == {'TOP': 1, 'AVERAGE': 1, 'SLOW': 1, 'UNCLASSIFIED': 1}, st['tierCounts'])

qs = {q['quizId']: q for q in g['quizzes']}
b1 = qs[q1]
check('Basics quiz: 3 submitted, 1 missing, average 7/12 = 58.33%, range 25-100',
      b1['submissions'] == 3 and b1['notSubmitted'] == 1 and float(b1['averagePercent']) == 58.33
      and float(b1['lowestPercent']) == 25 and float(b1['highestPercent']) == 100, b1)
check('most missed: Q3 and Q4 (1 of 3), then Q2 (2 of 3); Q1 everyone got right is not listed',
      [h['prompt'] for h in b1['hardestQuestions']] == ['Marks Q3', 'Marks Q4', 'Marks Q2']
      and float(b1['hardestQuestions'][0]['correctPercent']) == 33.33, b1['hardestQuestions'])

topics = {x['topic']: x for x in g['topics']}
check('class topics: Alpha 5/6 (weak only for Cal), Beta 2/6 (weak for Ben and Cal), Gamma 1/2',
      (topics['Alpha']['correct'], topics['Alpha']['total'], topics['Alpha']['studentsWeak']) == (5, 6, 1)
      and (topics['Beta']['correct'], topics['Beta']['total'], topics['Beta']['studentsWeak']) == (2, 6, 2)
      and topics['Beta']['mastery'] == 'WEAK' and (topics['Gamma']['correct'], topics['Gamma']['total']) == (1, 2), topics)
check("Ben's weak topics come from his answers", rows['Ben']['weakTopics'] == ['Beta'], rows['Ben'])

# ---- overview across courses
s, b = call('GET', '/api/teacher/marks', t)
mine = [c for c in b['data']['courses'] if c['courseId'] == cid]
check('marks overview lists the course with its summary',
      s == 200 and len(mine) == 1 and mine[0]['studentCount'] == 4 and float(mine[0]['averagePercent']) == 57.14
      and mine[0]['lastActivityAt'], b)

# ---- access control
t2, _ = register('Other Teacher', 'TEACHER')
s, b = call('GET', f'/api/teacher/courses/{cid}/gradebook', t2)
check("another teacher cannot open this gradebook (404)", s == 404, (s, b))
s, b = call('GET', '/api/teacher/marks', t2)
check("another teacher's overview does not include it", s == 200 and all(c['courseId'] != cid for c in b['data']['courses']), b)
s, b = call('GET', f'/api/teacher/courses/{cid}/gradebook', students['Ann'][0])
check('students cannot open the gradebook (403)', s == 403, (s, b))
s, b = call('GET', f'/api/teacher/courses/{cid}/gradebook')
check('signed-out requests are refused (401)', s == 401, (s, b))

passed = sum(results)
print(f'\n{passed}/{len(results)} checks passed')
sys.exit(0 if passed == len(results) else 1)
