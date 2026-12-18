"""需求 41。独立学生会话、同步开始、按接口统计最近秩 P95。"""
import argparse
import http.client
from collections import defaultdict
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
import json
import math
import os
import sys
from pathlib import Path
import threading
import time
from urllib.parse import urlsplit
from urllib.request import Request

# Windows 嵌入式 Python 的隔离模式不会添加脚本目录。
if sys.flags.isolated:
    sys.path.insert(0, str(Path(__file__).resolve().parent))
from client import Client, PAGES, check


class LoadClient(Client):
    """A single simulated student reuses the connection like a browser tab."""

    def __init__(self, username, password):
        super().__init__(username, password)
        origin = urlsplit(self.base)
        transport = http.client.HTTPSConnection if origin.scheme == "https" else http.client.HTTPConnection
        self.connection = transport(origin.hostname, origin.port, timeout=30)
        req = Request(self.base + "/auth/me")
        self.cookies.cookiejar.add_cookie_header(req)
        self.headers = {"Cookie": req.get_header("Cookie"), "Accept": "application/json"}

    def api(self, path, body=None):
        if not hasattr(self, "connection"):
            return super().api(path, body)
        headers = self.headers.copy()
        payload = None
        if body is not None:
            headers.update({"X-CSRF-TOKEN": self.token, "Content-Type": "application/json"})
            payload = json.dumps(body).encode()
        self.connection.request("POST" if body is not None else "GET", "/api" + path, payload, headers)
        with self.connection.getresponse() as response:
            result = json.load(response)
            check(response.status == 200 and result["code"] == "OK" and result["traceId"], "业务请求失败")
            return result["data"]


def now():
    return datetime.now(timezone.utc).isoformat()


def summarize(samples):
    groups = defaultdict(list)
    for path, elapsed, success in samples:
        groups[path].append((elapsed, success))
    report = {}
    for path, entries in groups.items():
        n = len(entries)
        p95 = sorted(ms for ms, _ in entries)[math.ceil(.95 * n) - 1]
        errors = sum(not good for _, good in entries)
        report[path] = dict(samples=n, errors=errors, p95Ms=p95, passed=not errors and p95 < 500)
    return report


def run(clients, rounds, application=None):
    start = []
    gate = threading.Barrier(len(clients), action=lambda: start.append(now()), timeout=60)

    def worker(index):
        client = clients[index]
        samples = []
        gate.wait()
        for i in range(rounds * len(PAGES)):
            path = PAGES[(index + i) % len(PAGES)]
            write = application and i < len(PAGES) and path == PAGES[1]
            begin = time.perf_counter()
            try:
                if write:
                    data = client.api("/applications", application)
                    success = (len(data) == 1 and data[0]["code"] == "OK"
                               and data[0]["key"] == application["shiftIds"][0])
                else:
                    success = isinstance(client.api(path)["items"], list)
            except Exception:
                success = False
            elapsed = (time.perf_counter() - begin) * 1000
            samples.append(("POST /applications" if write else "GET " + path, elapsed, success))
        return samples

    with ThreadPoolExecutor(max_workers=len(clients)) as pool:
        samples = [s for batch in pool.map(worker, range(len(clients))) for s in batch]
    return dict(users=len(clients), rounds=rounds, startUtc=start[0], endUtc=now(),
                interfaces=summarize(samples))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--environment", required=True, help="部署、数据量、网络及问答通道状态，不含凭据")
    parser.add_argument("--rounds", type=int, default=10)
    parser.add_argument("--isolated-demo", action="store_true", required=True)
    parser.add_argument("--submit-once", nargs=2, metavar=("POST_ID", "SHIFT_ID"))
    args = parser.parse_args()
    check(1 <= args.rounds <= 100, "每个会话运行 1 至 100 轮")
    names = json.loads(Path(os.environ["XF_USERS_FILE"]).read_text(encoding="utf-8-sig"))
    check(isinstance(names, list) and len(names) == len(set(names)) == 200, "需要 200 名不同的演示学生")
    with ThreadPoolExecutor(max_workers=8) as pool:
        clients = list(pool.map(lambda name: LoadClient(name, os.environ["XF_LOAD_PASSWORD"]), names))
    check(len({c.account for c in clients}) == 200, "登录后实际学生账号重复")
    application = None
    if args.submit_once:
        post, shift = args.submit_once
        check(post.isdecimal() and shift.isdecimal(), "请填写数字 ID")
        details = clients[0].api("/posts/" + post)
        check(any(s["shiftId"] == shift and s["admission"] == "APPLY" and s["remainingSeats"] >= 200
                  for s in details["shifts"]), "需要至少 200 个空余名额的演示班次")
        application = dict(postId=post, shiftIds=[shift])
    try:
        report = run(clients, args.rounds, application)
    finally:
        for client in clients:
            client.connection.close()
    report["transport"] = "HTTP/1.1 keep-alive per student"
    report["environment"] = args.environment
    print(json.dumps(report, indent=2, ensure_ascii=False))
    return all(i["passed"] for i in report["interfaces"].values())


if __name__ == "__main__":
    raise SystemExit(0 if main() else 1)
