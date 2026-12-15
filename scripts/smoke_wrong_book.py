# -*- coding: utf-8 -*-
"""错题本模块（04 §4.5 P-W01/P-W02/P-W04/P-W05）接口冒烟脚本。

用法：先启动后端（dev profile），再执行 python scripts/smoke_wrong_book.py
脚本会注册一个专用测试学员（手机号 MOBILE），全部断言用其名下错题数据完成。
"""
import json
import sys
import urllib.error
import urllib.request

sys.stdout.reconfigure(encoding='utf-8')

BASE = 'http://localhost:8080/api/portal/v1'
MOBILE = '19900000002'
PASSWORD = 'Test123456'
# 单选题：20 正确答案 D（故意答 A）；23 正确答案 C（故意答 A）
Q_STREAK = 20
Q_MANUAL = 23


def call(method, path, body=None, token=None, raw=False):
    url = BASE + path
    data = json.dumps(body).encode('utf-8') if body is not None else None
    req = urllib.request.Request(url, data=data, method=method)
    req.add_header('Content-Type', 'application/json')
    if token:
        req.add_header('Authorization', 'Bearer ' + token)
    try:
        with urllib.request.urlopen(req) as resp:
            text = resp.read().decode('utf-8')
            status = resp.status
    except urllib.error.HTTPError as e:
        text = e.read().decode('utf-8')
        status = e.code
    if raw:
        return status, text
    return status, json.loads(text) if text else {}


RESULTS = []


def check(name, ok, detail=''):
    RESULTS.append((name, ok, detail))
    print(('  [PASS] ' if ok else '  [FAIL] ') + name + (('   -> ' + str(detail)) if detail else ''))


def data_of(payload):
    return payload.get('data') if isinstance(payload, dict) else None


print('== 0. 准备测试学员 ==')
st, payload = call('POST', '/auth/sms-code', {'mobile': MOBILE, 'type': 'register'})
code = data_of(payload).get('devCode') if st < 400 else None
if code is None:
    # 已注册过：走验证码登录
    st, payload = call('POST', '/auth/sms-code', {'mobile': MOBILE, 'type': 'login'})
    code = data_of(payload).get('devCode')
    st, payload = call('POST', '/auth/login/sms', {'mobile': MOBILE, 'code': code})
else:
    st, payload = call('POST', '/auth/register', {'mobile': MOBILE, 'code': code, 'password': PASSWORD})
token = data_of(payload).get('accessToken') if st < 400 else None
check('测试学员登录取得 token（register/login）', bool(token), 'HTTP %s' % st)
if not token:
    print(json.dumps(payload, ensure_ascii=False))
    sys.exit(1)

print('== 1. 未登录访问错题接口应 401 ==')
st, payload = call('GET', '/wrong-questions/stats')
check('未带 token 访问 /wrong-questions/stats 返回 401', st == 401, 'HTTP %s code=%s' % (st, payload.get('code')))

print('== 2. P-W01 初始统计 ==')
st, payload = call('GET', '/wrong-questions/stats', token=token)
d = data_of(payload)
check('P-W01 初始统计为空态', st == 200 and d and d['total'] == 0 and d['toReviewCount'] == 0
      and d['masteredCount'] == 0 and d['masteryRate'] == 0 and d['top3'] == [], d)

print('== 3. 通过 P-P02 制造错题（每题错 2 次）==')
st, payload = call('POST', '/practice/start',
                   {'source': 'question', 'questionId': Q_STREAK, 'mode': 1, 'practiceId': 'smoke-streak'}, token)
q = data_of(payload)['questions'][0]
check('P-P01 单题出卷（不返回答案）',
      'answer' not in q and 'analysis' not in q and len(q['options']) == 4)

st, payload = call('POST', '/practice/start',
                   {'source': 'question', 'questionId': Q_MANUAL, 'mode': 1, 'practiceId': 'smoke-manual'}, token)
check('P-P01 第二题出卷', st == 200 and data_of(payload)['questions'][0]['id'] == Q_MANUAL)

for i in range(2):
    st, payload = call('POST', '/practice/smoke-streak/submit',
                       {'answers': [{'questionId': Q_STREAK, 'answer': 'A', 'durationSeconds': 8}], 'mode': 1}, token)
    r = data_of(payload)['results'][0]
    check('P-P02 第 %d 次答错（Q%d）' % (i + 1, Q_STREAK), st == 200 and r['isCorrect'] is False, r)

st, payload = call('POST', '/practice/smoke-manual/submit',
                   {'answers': [{'questionId': Q_MANUAL, 'answer': 'A', 'durationSeconds': 5}], 'mode': 1}, token)
check('P-P02 答错（Q%d）' % Q_MANUAL, st == 200 and data_of(payload)['results'][0]['isCorrect'] is False)

print('== 4. P-W02 列表字段与统计口径 ==')
st, payload = call('GET', '/wrong-questions', token=token)
d = data_of(payload)
check('P-W02 列表返回 2 条', st == 200 and d['total'] == 2 and len(d['list']) == 2)
by_q = {row['questionId']: row for row in d['list']}
row = by_q[Q_STREAK]
check('错误次数累加为 2', row['errorCount'] == 2, row['errorCount'])
check('纠正次数为 0', row['correctedCount'] == 0, row['correctedCount'])
check('状态为待复习(1)', row['status'] == 1, row['status'])
check('userAnswer 为最后一次作答快照(A)', row['userAnswer'] == 'A', row['userAnswer'])
check('correctAnswer 组装为正确项(D)', row['correctAnswer'] == 'D', row['correctAnswer'])
check('options 返回 4 个选项', len(row['options']) == 4 and row['options'][0]['key'] == 'A', row['options'])
check('返回题型与题干', row['type'] == 1 and bool(row['content']), (row['type'], row['content'][:16]))
check('lastWrongAt 非空', bool(row['lastWrongAt']), row['lastWrongAt'])

st, payload = call('GET', '/wrong-questions/stats', token=token)
d = data_of(payload)
check('P-W01 总数/待复习/已掌握/掌握率', st == 200 and d['total'] == 2 and d['toReviewCount'] == 2
      and d['masteredCount'] == 0 and d['masteryRate'] == 0, d)
check('P-W01 Top3 按错误次数降序', d['top3'][0]['questionId'] == Q_STREAK and d['top3'][0]['errorCount'] == 2, d['top3'])

st, payload = call('GET', '/wrong-questions?status=1', token=token)
check('按状态筛选 status=1', data_of(payload)['total'] == 2)
st, payload = call('GET', '/wrong-questions?status=2', token=token)
check('按状态筛选 status=2 为空', data_of(payload)['total'] == 0)
st, payload = call('GET', '/wrong-questions?type=1', token=token)
check('按题型筛选 type=1', data_of(payload)['total'] == 2)
st, payload = call('GET', '/wrong-questions?type=2', token=token)
check('按题型筛选 type=2 为空', data_of(payload)['total'] == 0)
st, payload = call('GET', '/wrong-questions?days=7', token=token)
check('按时间筛选 days=7', data_of(payload)['total'] == 2)
st, payload = call('GET', '/wrong-questions?days=30&sort=count', token=token)
check('按时间筛选 days=30 + 排序 sort=count', data_of(payload)['total'] == 2)
st, payload = call('GET', '/wrong-questions?page=2&pageSize=1', token=token)
check('分页 page=2&pageSize=1 返回第 2 条', data_of(payload)['total'] == 2 and len(data_of(payload)['list']) == 1)
st, payload = call('GET', '/wrong-questions?status=9', token=token)
check('非法 status 返回 10000', st == 400 and payload.get('code') == 10000, (st, payload.get('code')))
st, payload = call('GET', '/wrong-questions?days=15', token=token)
check('非法 days 返回 10000', st == 400 and payload.get('code') == 10000, (st, payload.get('code')))
st, payload = call('GET', '/wrong-questions?sort=bogus', token=token)
check('非法 sort 返回 10000', st == 400 and payload.get('code') == 10000, (st, payload.get('code')))

print('== 5. P-W04 标记已掌握 ==')
id_manual = by_q[Q_MANUAL]['id']
st, payload = call('POST', '/wrong-questions/%d/mastered' % id_manual, token=token)
check('标记已掌握成功', st == 200 and payload.get('code') == 0, payload)
st, payload = call('GET', '/wrong-questions?status=2', token=token)
d = data_of(payload)
check('列表可见已掌握项（status=2、纠正次数不变）',
      d['total'] == 1 and d['list'][0]['status'] == 2 and d['list'][0]['correctedCount'] == 0, d['list'][0])
st, payload = call('GET', '/wrong-questions/stats', token=token)
d = data_of(payload)
check('统计掌握率 = 1/2 = 50', d['masteredCount'] == 1 and d['toReviewCount'] == 1 and d['masteryRate'] == 50, d)
check('Top3 只含待复习错题', len(d['top3']) == 1 and d['top3'][0]['questionId'] == Q_STREAK, d['top3'])
st, payload = call('POST', '/wrong-questions/%d/mastered' % id_manual, token=token)
check('重复标记已掌握幂等成功', st == 200 and payload.get('code') == 0, payload)
st, payload = call('POST', '/wrong-questions/99999999/mastered', token=token)
check('标记不存在的错题返回 20011', st == 404 and payload.get('code') == 20011, (st, payload.get('code')))

print('== 6. P-W05 移除错题 ==')
st, payload = call('DELETE', '/wrong-questions/%d' % id_manual, token=token)
check('移除错题成功', st == 200 and payload.get('code') == 0, payload)
st, payload = call('DELETE', '/wrong-questions/%d' % id_manual, token=token)
check('重复移除返回 20011', st == 404 and payload.get('code') == 20011, (st, payload.get('code')))
st, payload = call('GET', '/wrong-questions', token=token)
check('移除后列表只剩 1 条', data_of(payload)['total'] == 1)

print('== 7. 连续答对 3 次自动置为已掌握 ==')
for i in range(3):
    st, payload = call('POST', '/practice/smoke-streak/submit',
                       {'answers': [{'questionId': Q_STREAK, 'answer': 'D', 'durationSeconds': 6}], 'mode': 1}, token)
    r = data_of(payload)['results'][0]
    check('第 %d 次答对（Q%d）' % (i + 1, Q_STREAK), st == 200 and r['isCorrect'] is True, r)
    st, payload = call('GET', '/wrong-questions', token=token)
    row = data_of(payload)['list'][0]
    check('  纠正次数 = %d' % (i + 1), row['correctedCount'] == i + 1, row['correctedCount'])
    check('  状态 = %s' % ('已掌握(2)' if i == 2 else '待复习(1)'), row['status'] == (2 if i == 2 else 1), row['status'])

st, payload = call('GET', '/wrong-questions/stats', token=token)
d = data_of(payload)
check('答对 3 次后待复习 0、掌握率 100', d['toReviewCount'] == 0 and d['masteredCount'] == 1
      and d['masteryRate'] == 100, d)
st, payload = call('GET', '/wrong-questions?status=1', token=token)
check('待复习筛选为空（重做模式无题可练）', data_of(payload)['total'] == 0)

failed = [name for name, ok, _ in RESULTS if not ok]
print('\n===== 冒烟结果：%d/%d 通过 =====' % (len(RESULTS) - len(failed), len(RESULTS)))
if failed:
    for name in failed:
        print('  未通过：' + name)
    sys.exit(1)
print('全部通过')
