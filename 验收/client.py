"""验收专用同源 HTTP 客户端。仅访问隔离演示环境。"""
import json
import os
import time
from urllib.request import Request, build_opener, HTTPRedirectHandler, HTTPCookieProcessor, ProxyHandler
from urllib.parse import urlsplit

PAGES = ("/posts", "/me/shifts?view=APPLYING", "/me/attendances", "/me/settlements")


def check(ok, message):
    if not ok:
        raise ValueError(message)


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


class Client:
    def __init__(self, username, password, role="STUDENT"):
        origin = os.environ["XF_DEMO_ORIGIN"].rstrip("/")
        parts = urlsplit(origin)
        check(parts.hostname and not (parts.username or parts.password or parts.path or parts.query or parts.fragment)
              and (parts.scheme == "https" or parts.scheme == "http" and parts.hostname in
                   {"localhost", "127.0.0.1", "::1"}), "请设置隔离环境 HTTPS 源或本机 HTTP 源")
        self.base = origin + "/api"
        self.cookies = HTTPCookieProcessor()
        self.http = build_opener(ProxyHandler({}), NoRedirect(), self.cookies)
        self.token = self.api("/auth/csrf")["token"]
        self.api("/auth/login", {"username": username, "password": password})
        self.token = self.api("/auth/csrf")["token"]
        me = self.api("/auth/me")
        check(role in me["roles"] and (role != "STUDENT" or me["qualificationStatus"] == "APPROVED"),
              "账号角色或资格不符合要求")
        self.account = me["accountId"]

    def open(self, path, body=None):
        headers, data = {}, None
        if body is not None:
            headers = {"X-CSRF-TOKEN": self.token, "Content-Type": "application/json"}
            data = json.dumps(body, ensure_ascii=False).encode()
        if path == "/ai/chat":
            headers["Accept"] = "text/event-stream"
        return self.http.open(Request(self.base + path, data, headers), timeout=30)

    def api(self, path, body=None):
        with self.open(path, body) as response:
            payload = json.load(response)
            check(response.status == 200 and payload["code"] == "OK" and payload["traceId"],
                  "接口响应不符合契约")
            return payload["data"]

    def chat(self, question, conversation=None):
        body = {"question": question}
        if conversation:
            body["conversationId"] = conversation
        start = time.perf_counter()
        with self.open("/ai/chat", body) as stream:
            check(stream.status == 200 and stream.headers.get_content_type() == "text/event-stream",
                  "未收到 SSE")
            return parse_stream(stream, start)


def parse_stream(stream, start):
    result = dict(text="", sources=[], firstMs=None, outcome=None)
    event = data = None
    for raw in stream:
        line = raw.decode("utf-8").rstrip("\r\n")
        if line.startswith("event:"):
            event = line[6:].strip()
        elif line.startswith("data:"):
            data = json.loads(line[5:])
        elif not line and data is not None:
            elapsed = (time.perf_counter() - start) * 1000
            check(result["outcome"] is None, "终止事件后仍有数据")
            if "answerId" not in result:
                check(event == "meta" and all(isinstance(data.get(k), str) and data[k]
                      for k in ["answerId", "conversationId", "traceId"]), "首帧缺少元数据")
                result["answerId"] = data["answerId"]
                result["conversationId"] = data["conversationId"]
            elif event == "delta":
                result["text"] += data["text"]
                if result["firstMs"] is None and data["text"].strip():
                    result["firstMs"] = elapsed
            elif event == "sources":
                result["sources"].extend(data["items"])
            elif event == "action":
                check(data["type"] in {"POSTS", "MY_HOURS", "UNIT_HOURS", "MAKEUP"}
                      and isinstance(data["filters"], dict), "未知只读工具")
                result["action"] = data
            elif event == "fallback":
                check(data["message"] and data["documentsPath"] and data["consultationText"], "兜底缺少入口")
                result["fallback"] = data
            elif event in ("done", "error"):
                result["durationMs"] = elapsed
                if event == "error":
                    check(data["retryable"] and data["message"] and data["traceId"], "错误缺少重试提示")
                    result["outcome"] = data["code"]
                else:
                    result["outcome"] = data["outcome"]
            else:
                raise ValueError("制度问答收到意外事件")
            event = data = None
    check(result["outcome"] and not event and data is None, "SSE 提前结束")
    if "fallback" in result:
        check(not result["text"] and not result["sources"] and
              result["fallback"]["reason"] == result["outcome"], "兜底事件不一致")
    return result
