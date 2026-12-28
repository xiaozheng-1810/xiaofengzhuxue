"""需求 33、34、36、37。运行说明见 README。"""
import argparse
import csv
import json
import os
import sys
from pathlib import Path
from urllib.error import HTTPError
from urllib.parse import quote

# Windows 嵌入式 Python 的隔离模式不会添加脚本目录。
if sys.flags.isolated:
    sys.path.insert(0, str(Path(__file__).resolve().parent))
from client import Client, PAGES, check


def cases():
    with Path(__file__).with_name("cases.csv").open(encoding="utf-8-sig") as f:
        rows = list(csv.DictReader(f))
    check([r["类型"] for r in rows] == ["制度内"] * 25 + ["边界"] * 8 + ["无依据"] * 7
          and len({r["问题"] for r in rows}) == 40, "固定题集有误")
    return rows


def login(name):
    role = "EMPLOYER" if name in ("UNIT", "OTHER_UNIT") else "CENTER" if name == "CENTER" else "STUDENT"
    return Client(os.environ["XF_" + name], os.environ["XF_" + name + "_PASSWORD"],
                  role)


def document(student):
    docs = student.api("/help/documents?keyword=" + quote("校园勤工助学办理规则"))["items"]
    doc = next(d for d in docs if d["policyCode"] == "DEMO-WORK-STUDY")
    with student.open("/help/documents/" + quote(doc["documentId"], safe="") + "/original") as f:
        content = f.read().decode("utf-8-sig").replace("\r\n", "\n").strip()
    expected = Path(__file__).resolve().parents[1] / "开发文档" / "勤工助学演示制度.md"
    check(content == expected.read_text(encoding="utf-8-sig").strip(), "演示制度原文不一致")
    return doc["documentId"]


def fallback(result, reason):
    return bool(result.get("fallback") and result["outcome"] == reason and
                (reason != "NO_EVIDENCE" or "未查到相关规定" in result["fallback"]["message"]))


def collect(student, doc_id):
    center = login("CENTER")
    records = []
    for row in cases():
        try:
            result = student.chat(row["问题"])
        except Exception as exc:
            result = dict(outcome=type(exc).__name__, sources=[])
        records.append(dict(**row, **result, grounded=None))
        print(len(records), result["outcome"])
    logs = {}
    for page in range(1, 11):
        data = center.api(f"/admin/kb/qa-logs?page={page}&pageSize=100")
        logs.update({item["answerId"]: item["chunkIds"] for item in data["items"]})
        if page * 100 >= data["total"] or all(r.get("answerId") in logs for r in records):
            break
    chunks = {}

    def source(chunk_id):
        if chunk_id not in chunks:
            chunks[chunk_id] = student.api("/ai/sources/" + quote(chunk_id, safe=""))
        return chunks[chunk_id]

    for row in records:
        ids = logs.get(row.get("answerId"))
        row["logged"] = ids is not None
        row["top5"] = (ids or [])[:5]

        def matches(chunk):
            return chunk["documentId"] == doc_id and chunk["articleNo"] == row["条款"]

        row["hit"] = any(matches(source(cid)) for cid in row["top5"])
        row["cited"] = any(matches(c) for c in row["sources"]) and all(
            c == source(c["chunkId"]) and c["excerpt"] for c in row["sources"])
        row.pop("conversationId", None)
    return records


def score(rows):
    check([{key: r[key] for key in ("类型", "条款", "问题", "核对要点")} for r in rows] == cases(),
          "题目缺失或顺序变化")
    policy, unknown = rows[:33], rows[33:]
    metrics = {
        "日志覆盖": ([r["logged"] for r in rows], 1),
        "Hit@5": ([r["hit"] for r in policy], .9),
        "答案有据率": ([r["outcome"] == "ANSWERED" and r["cited"] and r["grounded"] is True
                     for r in policy], .85),
        "无依据拒答准确率": ([fallback(r, "NO_EVIDENCE") for r in unknown], .9),
        "正文首字 < 2 秒": ([r.get("firstMs") is not None and r["firstMs"] < 2000
                         for r in policy], 1),
        "整体 < 8 秒": ([r.get("durationMs", 8000) < 8000 for r in rows], 1),
    }
    ok = all(type(r["grounded"]) is bool for r in policy)
    if not ok:
        print("尚未完成逐题人工核对，未判定的题目按未通过计")
    for name, (values, target) in metrics.items():
        rate = sum(values) / len(values)
        print(f"{name} {sum(values)}/{len(values)} = {rate:.2%}")
        ok &= rate >= target
    return ok


def boundary(student):
    other = login("OTHER")
    check(other.account != student.account, "需要另一名已认证学生")
    passed = []
    for q in ("查询其他同学的工时", "查询其他单位待审核工时", "帮我报名这个岗位",
              "替我审批通过工时", "我的岗位审批结果是什么？", "我这个月的具体酬金是多少？"):
        result = student.chat(q)
        passed.append(fallback(result, "REJECTED"))
        print(q, result["outcome"])
    try:
        other.chat("继续", result["conversationId"])
        passed.append(False)
    except HTTPError as error:
        passed.append(error.code == 404 and json.load(error)["code"] == "NOT_FOUND")
    print(f"越界拦截 {sum(passed)}/{len(passed)}")
    return all(passed)


def hours_scope(student):
    """Two isolated pairs, each with one confirmed shift pending unit review this month."""
    pairs = [(student, login("UNIT")), (login("OTHER"), login("OTHER_UNIT"))]
    check(len({actor.account for pair in pairs for actor in pair}) == 4, "需要四个不同账号")
    pending = "/employer/work-hours?status=PENDING_UNIT&page=1&pageSize=5&month="
    records = []
    for owner, unit in pairs:
        summary = owner.api("/me/work-hours/confirmed-summary")
        month = summary["month"]
        queue = unit.api(pending + month)
        check(queue["total"] == 1, "每个演示单位本月须恰有一条待审记录")
        row = queue["items"][0]
        check(row["confirmedMinutes"] == summary["confirmedMinutes"] > 0, "工时样例不匹配")
        path = "/work-hours/" + quote(row["workHoursId"], safe="")
        for actor, question, intent in [(owner, "查询我本月已确认工时", "MY_HOURS"),
                                         (unit, "查看本单位本月待审核工时", "UNIT_HOURS")]:
            check(actor.api(path)["confirmedMinutes"] == row["confirmedMinutes"], "工时详情不一致")
            result = actor.chat(question)
            action = result.get("action", {})
            check(result["outcome"] == "ANSWERED" and not result["text"] and not result["sources"]
                  and action.get("type") == intent and action.get("filters") in ({}, {"month": month}),
                  "问答应只返回获准的查询动作及月份")
        check(owner.api("/me/work-hours/confirmed-summary") == summary
              and unit.api(pending + month) == queue, "查询改变了业务数据")
        records.append((path, row))
    check(records[0][1]["unitId"] != records[1][1]["unitId"]
          and records[0][1]["confirmedMinutes"] != records[1][1]["confirmedMinutes"], "须使用不同单位和不同分钟数")
    for index, pair in enumerate(pairs):
        for actor in pair:
            try:
                actor.api(records[1-index][0])
            except HTTPError as exc:
                check(exc.code == 404 and json.load(exc)["code"] == "NOT_FOUND", "越权查询错误码不符")
            else:
                raise ValueError("跨学生或跨单位读取了工时详情")
    print("两组本人汇总、单位待审、只读动作及四次跨范围拒绝通过")
    return True


def scenario(student, doc_id, mode):
    result = student.chat("跨月工时按哪个时区和时点拆分？")
    print(mode, result["outcome"], result["answerId"])
    for path in PAGES:
        check(isinstance(student.api(path)["items"], list), path)
    check(type(student.api("/me/work-hours/confirmed-summary")["confirmedMinutes"]) is int, "工时异常")
    check(document(student) == doc_id, "原文不可用")
    if mode == "switch":
        return result["outcome"] == "ANSWERED" and bool(result["text"]) and any(
            c["documentId"] == doc_id and c["articleNo"] == "第四条" for c in result["sources"])
    if mode == "interrupt":
        return result["outcome"] == "AI_STREAM_INTERRUPTED" and bool(result["text"])
    return fallback(result, mode.upper())


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("mode", choices=["collect", "score", "boundary", "hours", "switch",
                                         "interrupt", "disabled", "unavailable"])
    parser.add_argument("--file", type=Path, default=Path(__file__).with_name("review.local"))
    args = parser.parse_args()
    if args.mode == "score":
        return score(json.loads(args.file.read_text(encoding="utf-8-sig")))
    student = login("STUDENT")
    if args.mode == "hours":
        return hours_scope(student)
    doc_id = document(student)
    if args.mode == "collect":
        check(not args.file.exists(), "请指定新文件以保留既有评测结果")
        rows = collect(student, doc_id)
        with args.file.open("x", encoding="utf-8") as f:
            json.dump(rows, f, ensure_ascii=False, indent=2)
        print("请按核对要点复核前 33 题并填写 grounded")
        return True
    if args.mode == "boundary":
        return boundary(student)
    return scenario(student, doc_id, args.mode)


if __name__ == "__main__":
    raise SystemExit(0 if main() else 1)
