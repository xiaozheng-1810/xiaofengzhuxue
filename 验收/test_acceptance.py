"""离线固定样例。无需数据库、外部网络或模型。"""
from contextlib import redirect_stdout
from http.server import BaseHTTPRequestHandler, HTTPServer
import io
import json
import os
import threading
import time
import unittest
from unittest.mock import Mock, patch

from capacity import run, summarize
from client import Client, parse_stream
from evaluate import cases, collect, score, scenario


def frames(*events):
    meta = ("meta", dict(traceId="t", conversationId="c", answerId="a"))
    return "".join(f"event:{name}\r\ndata:{json.dumps(data, ensure_ascii=False)}\r\n\r\n"
                   for name, data in (meta, *events)).encode()


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def do_GET(self):
        if self.path == "/api/auth/csrf":
            data = {"token": "new" if self.headers.get("Cookie") == "sid=2" else "old"}
        elif self.path == "/api/auth/me":
            data = dict(roles=["STUDENT"], qualificationStatus="APPROVED", accountId="1")
        else:
            self.send_error(404)
            return
        self.reply(data, self.headers.get("Cookie", "sid=1"))

    def reply(self, data, cookie):
        self.send_response(200)
        self.send_header("Set-Cookie", cookie + "; Path=/api")
        self.end_headers()
        self.wfile.write(json.dumps(dict(code="OK", data=data, traceId="t")).encode())

    def do_POST(self):
        self.rfile.read(int(self.headers["Content-Length"]))
        if self.path == "/api/auth/login" and self.headers["X-CSRF-TOKEN"] == "old":
            self.reply({}, "sid=2")
        elif self.path == "/api/ai/chat" and self.headers["X-CSRF-TOKEN"] == "new":
            self.send_response(200)
            self.send_header("Content-Type", "text/event-stream;charset=UTF-8")
            self.end_headers()
            for b in frames(("delta", {"text": "工时"}), ("done", {"outcome": "ANSWERED"})):
                self.wfile.write(bytes([b]))
        else:
            self.send_error(403)


class Tests(unittest.TestCase):
    def test_login_and_chat(self):
        with HTTPServer(("127.0.0.1", 0), Handler) as server:
            thread = threading.Thread(target=server.serve_forever)
            thread.start()
            try:
                with patch.dict(os.environ, XF_DEMO_ORIGIN=f"http://127.0.0.1:{server.server_port}"):
                    result = Client("demo", "fake").chat("工时")
                    self.assertEqual(result["text"], "工时")
                    self.assertLessEqual(result["firstMs"], result["durationMs"])
            finally:
                server.shutdown()
                thread.join()

    def test_stream_failures(self):
        delta = ("delta", dict(text="部分"))
        done = ("done", dict(outcome="ANSWERED"))
        error = ("error", dict(code="AI_STREAM_INTERRUPTED", message="重试", traceId="t", retryable=True))
        for stream in (frames(delta), frames(delta, done, done), frames(delta, error, done)):
            with self.assertRaises(ValueError):
                parse_stream(io.BytesIO(stream), time.perf_counter())
        result = parse_stream(io.BytesIO(frames(delta, error)), time.perf_counter())
        self.assertEqual(result["outcome"], "AI_STREAM_INTERRUPTED")

    @patch("evaluate.document", return_value="d")
    def test_fallback(self, _):
        student = Mock()
        student.api.return_value = dict(items=[], confirmedMinutes=0)
        for reason in ("UNAVAILABLE", "DISABLED"):
            f = dict(reason=reason, message="故障", documentsPath="/help", consultationText="联系中心")
            raw = frames(("fallback", f), ("done", dict(outcome=reason)))
            student.chat.return_value = parse_stream(io.BytesIO(raw), time.perf_counter())
            self.assertTrue(scenario(student, "d", reason.lower()))

    @patch("evaluate.login")
    def test_scoring(self, login):
        rows = cases()
        student = Mock()
        chunks = {str(i): dict(documentId="d", articleNo=r["条款"], chunkId=str(i), excerpt="原文")
                  for i, r in enumerate(rows)}
        student.api.side_effect = lambda path: chunks[path.split("/")[-1]]
        student.chat.side_effect = [
            dict(answerId=str(i), outcome="ANSWERED", sources=[chunks[str(i)]], durationMs=7, firstMs=1)
            if i < 33 else dict(answerId=str(i), outcome="NO_EVIDENCE", sources=[], durationMs=2,
                                fallback=dict(message="未查到相关规定")) for i in range(40)]
        logs = [dict(answerId=str(i), chunkIds=[str(i)]) for i in range(40)]
        logs[0]["chunkIds"] = ["5"] * 5 + ["0"]
        login.return_value.api.return_value = dict(items=logs, total=40)
        with redirect_stdout(io.StringIO()):
            review = collect(student, "d")
            self.assertFalse(review[0]["hit"])
            self.assertFalse(score(review))
            for r in review[:33]:
                r["grounded"] = True
            self.assertTrue(score(review))
            review[0]["durationMs"] = 8000
            self.assertFalse(score(review))

    def test_capacity(self):
        self.assertFalse(summarize([("p", 499, True)] * 18 + [("p", 500, True)] * 2)["p"]["passed"])
        clients = [Mock() for _ in range(4)]
        for client in clients:
            client.api.side_effect = lambda path, *args: [{"code": "OK", "key": "1"}] if args else {"items": []}
        report = run(clients, 2, dict(shiftIds=["1"]))["interfaces"]
        self.assertEqual(report["POST /applications"]["samples"], 4)
        self.assertEqual(sum(v["samples"] for v in report.values()), 32)
        self.assertTrue(all(v["errors"] == 0 for v in report.values()))


if __name__ == "__main__":
    unittest.main()
