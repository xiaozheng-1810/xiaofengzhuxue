#!/usr/bin/env python
"""填充小蜂助学本地演示数据，供演示使用。

用法（仓库根目录，先启动后端）：
    python scripts/seed-demo-data.py                 # 清空业务库后重建演示数据
    python scripts/seed-demo-data.py --skip-ai       # 不处理制度知识库与小蜂问答
    python scripts/seed-demo-data.py --keep-accounts # 仅保留已有账号(开发调试用)

演示账号统一密码 123456：
    管理员    admin / admin2
    资助中心  center / center2
    学生      stu01 ~ stu12
    用工方    emp01 ~ emp08
"""
from __future__ import annotations

import argparse
import datetime as dt
import hashlib
import json
import math
import os
import random
import struct
import sys
import time
import urllib.error
import urllib.request
import uuid
import zlib
from http.cookiejar import CookieJar
from pathlib import Path

try:
    import bcrypt
    import pymysql
except ImportError:  # pragma: no cover
    print("缺少 Python 依赖，请先执行: python -m pip install pymysql bcrypt")
    raise

ROOT = Path(__file__).resolve().parents[1]
TZ = dt.timezone(dt.timedelta(hours=8))
UTC = dt.timezone.utc
PW = "123456"
NOW = dt.datetime.now(TZ)
MONTH = NOW.date().replace(day=1)
PREV_MONTH = (MONTH - dt.timedelta(days=1)).replace(day=1)


def read_env(path: Path) -> dict[str, str]:
    values: dict[str, str] = {}
    if not path.exists():
        return values
    for raw in path.read_text(encoding="utf-8-sig").splitlines():
        line = raw.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, value = line.split("=", 1)
        key, value = key.strip(), value.strip()
        if len(value) >= 2 and value[0] == value[-1] and value[0] in ("'", '"'):
            value = value[1:-1]
        values[key] = value
    return values


def load_settings() -> dict:
    env = read_env(ROOT / ".env")
    env_path = ROOT / ".env"
    if not env:
        env_path = ROOT / "output" / "springai-check" / ".env.local"
        env = read_env(env_path)
    port = int(env.get("APP_PORT", "8080"))
    db_port = 3306
    if env.get("APP_DB_URL"):
        url = env["APP_DB_URL"]
        if "127.0.0.1:" in url:
            db_port = int(url.split("127.0.0.1:", 1)[1].split("/", 1)[0].split("?", 1)[0])
    elif env.get("APP_LOCAL_MYSQL", "").lower() in ("1", "true", "yes", "on", "auto"):
        db_port = int(env.get("APP_LOCAL_MYSQL_PORT", "33306"))
    files_dir = env.get("APP_FILE_DIR", "data/local-files")
    if not Path(files_dir).is_absolute():
        files_dir = str((ROOT / files_dir).resolve())
    return {
        "env": env, "env_path": env_path,
        "origin": f"http://127.0.0.1:{port}",
        "db": dict(host="127.0.0.1", port=db_port, user=env.get("APP_DB_USER", "xiaofeng"),
                   password=env.get("APP_DB_PASSWORD", ""), database="xiaofengzhuxue",
                   charset="utf8mb4", autocommit=False, cursorclass=pymysql.cursors.DictCursor),
        "files_dir": Path(files_dir),
        "admin_username": env.get("APP_ADMIN_USERNAME", "admin"),
        "admin_password": env.get("APP_ADMIN_PASSWORD", PW),
        "center_username": env.get("APP_CENTER_USERNAME", "center"),
        "center_password": env.get("APP_CENTER_PASSWORD", PW),
    }


def iso(value: dt.datetime) -> str:
    return value.astimezone(TZ).isoformat(timespec="seconds")


def u(value: dt.datetime) -> dt.datetime:
    return value.astimezone(UTC).replace(tzinfo=None)


def month_start(month: dt.date) -> dt.date:
    return month.replace(day=1)


def in_month(month: dt.date, day: int, hour: int, minute: int = 0) -> dt.datetime:
    return dt.datetime(month.year, month.month, day, hour, minute, tzinfo=TZ)


def png_bytes(width: int = 96, height: int = 64) -> bytes:
    def chunk(tag: bytes, data: bytes) -> bytes:
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)
    row = bytearray()
    for x in range(width):
        row += bytes((40, 110, 90)) if (x // 12 + 0) % 2 == 0 else bytes((245, 245, 235))
    raw = b"".join(b"\x00" + bytes(row) for _ in range(height))
    ihdr = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr) + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b"")


def hash_pw(plain: str) -> str:
    return bcrypt.hashpw(plain.encode(), bcrypt.gensalt(rounds=10, prefix=b"2a")).decode()


# ---------------------------------------------------------------------------
# HTTP 客户端
# ---------------------------------------------------------------------------
class ApiError(RuntimeError):
    def __init__(self, method: str, path: str, status: int, body: str):
        super().__init__(f"{method} {path} -> HTTP {status}: {body[:700]}")
        self.code = None
        try:
            self.code = json.loads(body).get("code")
        except Exception:
            pass


class Client:
    def __init__(self, origin: str, username: str | None = None, password: str | None = None):
        self.origin = origin.rstrip("/")
        self.jar = CookieJar()
        self.opener = urllib.request.build_opener(
            urllib.request.ProxyHandler({}), urllib.request.HTTPCookieProcessor(self.jar))
        self.token = ""
        if username is not None:
            self.login(username, password or PW)
        else:
            self.refresh_csrf()

    def request(self, method: str, path: str, body=None, headers=None, raw=False):
        url = self.origin + "/api" + path
        hdrs = dict(headers or {})
        data = None
        if body is not None:
            if isinstance(body, (bytes, bytearray)):
                data = bytes(body)
            elif isinstance(body, str):
                data = body.encode("utf-8")
            else:
                data = json.dumps(body, ensure_ascii=False).encode("utf-8")
                hdrs.setdefault("Content-Type", "application/json")
        if method != "GET":
            hdrs["X-CSRF-TOKEN"] = self.token
        req = urllib.request.Request(url, data=data, headers=hdrs, method=method)
        try:
            with self.opener.open(req, timeout=180) as resp:
                payload = resp.read()
                return payload if raw else json.loads(payload.decode("utf-8"))
        except urllib.error.HTTPError as err:
            text = err.read().decode("utf-8", "replace")
            raise ApiError(method, path, err.code, text) from None

    def api(self, method: str, path: str, body=None):
        payload = self.request(method, path, body)
        if payload.get("code") != "OK":
            raise ApiError(method, path, 200, json.dumps(payload, ensure_ascii=False))
        return payload.get("data")

    def get(self, path): return self.api("GET", path)
    def post(self, path, body=None): return self.api("POST", path, body)
    def put(self, path, body=None): return self.api("PUT", path, body)
    def patch(self, path, body=None): return self.api("PATCH", path, body)

    def refresh_csrf(self) -> str:
        self.token = self.request("GET", "/auth/csrf")["data"]["token"]
        return self.token

    def login(self, username: str, password: str):
        self.refresh_csrf()
        self.api("POST", "/auth/login", {"username": username, "password": password})
        self.refresh_csrf()
        return self.api("GET", "/auth/me")

    def multipart(self, path: str, fields: dict, files: dict | None = None):
        boundary = "----xfseed" + uuid.uuid4().hex
        body = bytearray()
        for name, value in fields.items():
            body += f"--{boundary}\r\n".encode()
            body += f'Content-Disposition: form-data; name="{name}"\r\n'.encode()
            if isinstance(value, (dict, list)):
                body += b"Content-Type: application/json\r\n\r\n"
                body += json.dumps(value, ensure_ascii=False).encode()
            else:
                body += b"\r\n" + str(value).encode()
            body += b"\r\n"
        for name, (filename, content, mime) in (files or {}).items():
            body += f"--{boundary}\r\n".encode()
            body += f'Content-Disposition: form-data; name="{name}"; filename="{filename}"\r\n'.encode()
            body += f"Content-Type: {mime}\r\n\r\n".encode()
            body += content + b"\r\n"
        body += f"--{boundary}--\r\n".encode()
        payload = self.request("POST", path, bytes(body),
                               {"Content-Type": f"multipart/form-data; boundary={boundary}"})
        if payload.get("code") != "OK":
            raise ApiError("POST", path, 200, json.dumps(payload, ensure_ascii=False))
        return payload.get("data")

    def chat(self, question: str, conversation_id: str | None = None):
        body = {"question": question}
        if conversation_id:
            body["conversationId"] = conversation_id
        data = json.dumps(body, ensure_ascii=False).encode("utf-8")
        req = urllib.request.Request(self.origin + "/api/ai/chat", data=data,
                                     headers={"X-CSRF-TOKEN": self.token, "Content-Type": "application/json"},
                                     method="POST")
        events: dict[str, object] = {"text": "", "sources": [], "outcome": None}
        event = None
        payload = None
        try:
            with self.opener.open(req, timeout=180) as resp:
                for raw in resp:
                    line = raw.decode("utf-8").rstrip("\r\n")
                    if line.startswith("event:"):
                        event = line[6:].strip()
                    elif line.startswith("data:"):
                        payload = json.loads(line[5:])
                    elif not line and payload is not None:
                        if event == "meta":
                            events["answerId"] = payload.get("answerId")
                            events["conversationId"] = payload.get("conversationId")
                        elif event == "delta":
                            events["text"] = str(events["text"]) + payload.get("text", "")
                        elif event == "sources":
                            events["sources"] = list(events["sources"]) + payload.get("items", [])
                        elif event == "done":
                            events["outcome"] = payload.get("outcome")
                        elif event == "fallback":
                            events["fallback"] = payload
                        elif event == "error":
                            events["outcome"] = payload.get("code")
                        event = payload = None
        except urllib.error.HTTPError as err:
            raise ApiError("POST", "/ai/chat", err.code, err.read().decode("utf-8", "replace")) from None
        return events


# ---------------------------------------------------------------------------
# MySQL 辅助
# ---------------------------------------------------------------------------
class Store:
    def __init__(self, config: dict):
        self.conn = pymysql.connect(**config)
        self.now_utc = u(NOW)

    def close(self):
        try:
            self.conn.close()
        except Exception:
            pass

    def _adapt(self, value):
        if isinstance(value, dt.datetime) and value.tzinfo is not None:
            return u(value)
        return value

    def query(self, sql: str, args=None):
        with self.conn.cursor() as cur:
            cur.execute(sql, args or ())
            return cur.fetchall()

    def one(self, sql: str, args=None):
        rows = self.query(sql, args)
        return rows[0] if rows else None

    def scalar(self, sql: str, args=None):
        row = self.one(sql, args)
        return next(iter(row.values())) if row else None

    def execute(self, sql: str, args=None):
        with self.conn.cursor() as cur:
            cur.execute(sql, args or ())
            return cur.lastrowid

    def put(self, table: str, **values) -> int:
        cols = list(values)
        sql = f"INSERT INTO `{table}` ({','.join('`' + c + '`' for c in cols)}) VALUES ({','.join(['%s'] * len(cols))})"
        return self.execute(sql, [self._adapt(values[c]) for c in cols])

    def update(self, table: str, where: str, args: tuple, **values) -> None:
        cols = list(values)
        sql = f"UPDATE `{table}` SET {','.join('`' + c + '`=%s' for c in cols)} WHERE {where}"
        self.execute(sql, [self._adapt(values[c]) for c in cols] + list(args))

    def reset(self) -> None:
        keep = {"flyway_schema_history", "sys_role", "sys_permission", "sys_role_permission",
                "qa_config", "qa_channel"}
        tables = [next(iter(r.values())) for r in self.query("SHOW TABLES")]
        with self.conn.cursor() as cur:
            cur.execute("SET FOREIGN_KEY_CHECKS=0")
            for table in tables:
                if table not in keep:
                    cur.execute(f"TRUNCATE TABLE `{table}`")
            cur.execute("UPDATE qa_channel SET active_index_id=NULL")
            cur.execute("SET FOREIGN_KEY_CHECKS=1")
            cur.execute("INSERT INTO publication_policy(duration_hours, configured_at) VALUES (72, UTC_TIMESTAMP(3))")
        self.conn.commit()

    def commit(self):
        self.conn.commit()


# ---------------------------------------------------------------------------
# 演示数据定义
# ---------------------------------------------------------------------------
COLLEGES = [
    ("XF_COL_COMP", "计算机与信息工程学院"), ("XF_COL_ECON", "经济与管理学院"),
    ("XF_COL_ME", "机械工程学院"), ("XF_COL_ART", "艺术设计学院"), ("XF_COL_LANG", "外国语学院"),
]
CATEGORIES = [
    ("XFS_CAMPUS", "校内勤工助学"), ("XFS_MERCHANT", "校内商户"), ("XFS_LIBRARY", "图书馆与教辅"),
    ("XFS_LAB", "实验室与科研助理"), ("XFS_EVENT", "活动与会务"),
]
LOCATIONS = [
    ("XF_LOC_LIB", "图书馆一楼总服务台", "图书馆一楼大厅东侧"),
    ("XF_LOC_CANTEEN", "第一学生食堂", "第一学生食堂二楼窗口"),
    ("XF_LOC_LAB", "信息楼实验中心", "信息楼三层 305 室"),
    ("XF_LOC_OFFICE", "行政服务大厅", "行政楼一层服务大厅"),
    ("XF_LOC_GYM", "体育馆器材室", "体育馆一层器材室"),
    ("XF_LOC_CONF", "学术报告中心", "学术报告厅一楼会务处"),
]
STUDENT_ROWS = [
    ("stu01", "张小明", "2024010101", "XF_COL_COMP", False, "13800000001", "APPROVED"),
    ("stu02", "李思雨", "2024010102", "XF_COL_ECON", True, "13800000002", "APPROVED"),
    ("stu03", "王浩然", "2024010103", "XF_COL_ME", False, "13800000003", "APPROVED"),
    ("stu04", "陈雨桐", "2024010104", "XF_COL_ART", False, "13800000004", "APPROVED"),
    ("stu05", "刘子涵", "2024010105", "XF_COL_LANG", True, "13800000005", "APPROVED"),
    ("stu06", "赵梓轩", "2024010106", "XF_COL_COMP", False, "13800000006", "APPROVED"),
    ("stu07", "孙梦琪", "2024010107", "XF_COL_ECON", False, "13800000007", "APPROVED"),
    ("stu08", "周欣怡", "2024010108", "XF_COL_ME", True, "13800000008", "APPROVED"),
    ("stu09", "吴俊杰", "2024010109", "XF_COL_COMP", False, "13800000009", "PENDING"),
    ("stu10", "郑雅婷", "2024010110", "XF_COL_ART", False, "13800000010", "PENDING"),
    ("stu11", "冯子墨", "2024010111", "XF_COL_LANG", False, "13800000011", "RETURNED"),
    ("stu12", "蒋雨萱", "2024010112", "XF_COL_ECON", False, "13800000012", "APPROVED"),
]
UNITS = [
    ("emp01", "青禾图书馆", "SCHOOL_DEPARTMENT", "马老师", "13900000001", "APPROVED"),
    ("emp02", "杏林食堂", "CAMPUS_MERCHANT", "刘经理", "13900000002", "APPROVED"),
    ("emp03", "启航信息中心", "SCHOOL_DEPARTMENT", "赵主任", "13900000003", "APPROVED"),
    ("emp04", "向阳行政服务中心", "SCHOOL_DEPARTMENT", "钱老师", "13900000004", "APPROVED"),
    ("emp05", "灵动体育馆", "SCHOOL_DEPARTMENT", "孙老师", "13900000005", "APPROVED"),
    ("emp06", "星光会务服务", "CAMPUS_MERCHANT", "周经理", "13900000006", "APPROVED"),
    ("emp07", "清风文印社", "CAMPUS_MERCHANT", "吴经理", "13900000007", "PENDING"),
    ("emp08", "晨光便利店", "CAMPUS_MERCHANT", "郑经理", "13900000008", "RETURNED"),
]

POST_SPECS = [
    # key, unit, title, category, location, rate, subsidy(amount,rule,threshold), hardship, status
    dict(key="lib_guide", unit="emp01", title="图书整理与借阅引导", category="XFS_LIBRARY", loc="XF_LOC_LIB",
         rate="18.00", subsidy=("10.00", "FULL_SHIFT", None), hardship=True, status="PUBLISHED",
         desc="负责图书馆一楼服务台的借还书引导、图书上架和阅览区秩序维护。", req="做事细心，沟通耐心；每周可到岗两次以上。"),
    dict(key="lib_night", unit="emp01", title="自习室夜间值守", category="XFS_LIBRARY", loc="XF_LOC_LIB",
         rate="20.00", subsidy=None, hardship=False, status="PUBLISHED",
         desc="负责晚间自习室的秩序维护、设备检查和闭馆提醒。", req="晚间可到岗，责任心强。"),
    dict(key="canteen_window", unit="emp02", title="食堂窗口服务", category="XFS_MERCHANT", loc="XF_LOC_CANTEEN",
         rate="18.00", subsidy=("8.00", "HAS_APPROVED_MINUTES", None), hardship=False, status="PUBLISHED",
         desc="负责食堂二楼窗口打饭、餐具补给和窗口卫生。", req="持健康证优先，能适应午晚高峰。"),
    dict(key="canteen_kitchen", unit="emp02", title="后厨帮工", category="XFS_MERCHANT", loc="XF_LOC_CANTEEN",
         rate="19.00", subsidy=None, hardship=False, status="PUBLISHED",
         desc="负责后厨食材初加工、餐具清洗和操作台清洁。", req="吃苦耐劳，注意食品安全。"),
    dict(key="lab_ops", unit="emp03", title="机房运维助理", category="XFS_LAB", loc="XF_LOC_LAB",
         rate="22.00", subsidy=("12.00", "MIN_APPROVED_MINUTES", 120), hardship=False, status="PUBLISHED",
         desc="协助信息中心维护机房设备、巡检电脑并处理基础故障。", req="计算机相关专业优先，能值晚班。"),
    dict(key="office_guide", unit="emp04", title="行政大厅引导", category="XFS_CAMPUS", loc="XF_LOC_OFFICE",
         rate="18.00", subsidy=None, hardship=False, status="PUBLISHED",
         desc="在行政服务大厅引导办事师生取号、填表和资料领取。", req="普通话标准，待人热情。"),
    dict(key="gym_equipment", unit="emp05", title="体育馆器材管理", category="XFS_CAMPUS", loc="XF_LOC_GYM",
         rate="18.00", subsidy=("6.00", "FULL_SHIFT", None), hardship=False, status="PUBLISHED",
         desc="负责体育馆器材室借还登记、器材整理和场地巡查。", req="身体健康，做事有条理。"),
    dict(key="conference_setup", unit="emp06", title="会务布置", category="XFS_EVENT", loc="XF_LOC_CONF",
         rate="20.00", subsidy=("5.00", "HAS_APPROVED_MINUTES", None), hardship=False, status="PUBLISHED",
         desc="负责学术报告厅会议桌椅布置、材料摆放和茶歇服务。", req="有会务经验优先。"),
    dict(key="lib_pending", unit="emp01", title="图书漂流角管理", category="XFS_LIBRARY", loc="XF_LOC_LIB",
         rate="17.00", subsidy=None, hardship=False, status="PENDING_REVIEW",
         desc="负责图书漂流角的图书登记、整理与推荐展示。", req="热爱阅读，有创意。"),
    dict(key="canteen_returned", unit="emp02", title="面点档口助理", category="XFS_MERCHANT", loc="XF_LOC_CANTEEN",
         rate="18.50", subsidy=None, hardship=False, status="RETURNED",
         desc="协助面点档口备餐与售卖。", req="能早起，有健康证。"),
    dict(key="office_draft", unit="emp04", title="会议材料整理", category="XFS_CAMPUS", loc="XF_LOC_OFFICE",
         rate="18.00", subsidy=None, hardship=False, status="DRAFT",
         desc="协助整理归档会议纪要、打印装订材料。", req="熟悉办公软件。"),
    dict(key="gym_unpublished", unit="emp05", title="游泳馆救生员助理", category="XFS_CAMPUS", loc="XF_LOC_GYM",
         rate="19.00", subsidy=None, hardship=False, status="UNPUBLISHED",
         desc="协助救生员进行泳池安全巡查和器材检查。", req="持有救生证。"),
]

UNIT_TYPES = {"SCHOOL_DEPARTMENT": "学校用工部门", "CAMPUS_MERCHANT": "校内商户"}


class Seed:
    def __init__(self, store: Store, settings: dict):
        self.s = store
        self.settings = settings
        self.users: dict[str, int] = {}
        self.dicts: dict[str, dict[str, int]] = {"colleges": {}, "post-categories": {}, "locations": {}}
        self.students: dict[str, dict] = {}
        self.employers: dict[str, dict] = {}
        self.posts: dict[str, dict] = {}
        self.shifts: dict[str, dict] = {}
        self.work_count = 0
        self.app_count = 0
        self.assignment_count = 0

    # ------------------------------------------------------------------
    def seed_base(self):
        pw = hash_pw(PW)
        # 单位类型
        for order, (code, label) in enumerate([("SCHOOL_DEPARTMENT", "学校用工部门"), ("CAMPUS_MERCHANT", "校内商户")], 10):
            self.s.put("sys_dict_item", dict_code="UNIT_TYPE", item_code=code, label=label, sort_order=order)
        for order, (code, label) in enumerate(COLLEGES, 10):
            self.dicts["colleges"][code] = self.s.put("sys_dict_item", dict_code="COLLEGE", item_code=code, label=label, sort_order=order)
        for order, (code, label) in enumerate(CATEGORIES, 10):
            self.dicts["post-categories"][code] = self.s.put("sys_dict_item", dict_code="POST_CATEGORY", item_code=code, label=label, sort_order=order)
        # 账号与角色
        staff = [("admin", "系统管理员", "ADMIN"), ("admin2", "系统管理员李老师", "ADMIN"),
                 ("center", "资助管理中心", "CENTER"), ("center2", "资助管理中心王老师", "CENTER")]
        # 环境中的自定义管理员/中心账号也一并创建
        env = self.settings["env"]
        for env_u, env_p, role, name in (
                (env.get("APP_ADMIN_USERNAME"), env.get("APP_ADMIN_PASSWORD"), "ADMIN", "系统管理员"),
                (env.get("APP_CENTER_USERNAME"), env.get("APP_CENTER_PASSWORD"), "CENTER", "资助管理中心")):
            if env_u and env_u not in {x[0] for x in staff}:
                staff.append((env_u, name, role))
        for username, display, role in staff:
            uid = self._create_user(username, display, pw, role)
            self.users[username] = uid
        # 月度上限、时薪档位、公示期
        limit = self.s.put("monthly_hour_limit", effective_month=PREV_MONTH, limit_minutes=2400,
                           configured_by_id=self.users["center"], change_reason="演示环境设置月度上限 40 小时")
        self.limit_rule_id = limit
        self.s.put("monthly_hour_limit", effective_month=MONTH, limit_minutes=2400,
                   configured_by_id=self.users["center"], change_reason="演示环境延续 40 小时")
        next_month = (MONTH.replace(day=28) + dt.timedelta(days=4)).replace(day=1)
        self.s.put("monthly_hour_limit", effective_month=next_month,
                   limit_minutes=2400, configured_by_id=self.users["center"], change_reason="演示环境下一月上限")
        for code, label, rate in [("RATE_A", "基础时薪", "18.00"), ("RATE_B", "技能时薪", "20.00"), ("RATE_C", "夜间时薪", "22.00")]:
            self.s.put("wage_rate", rate_code=code, revision_no=1, label=label, hourly_rate=rate,
                       status="ACTIVE", configured_by_id=self.users["center"])
        # 地点
        for code, name, address in LOCATIONS:
            lid = self.s.put("work_location", location_code=code, public_token=os.urandom(24), status="ACTIVE")
            self.s.put("work_location_version", location_id=lid, revision_no=1, name=name, address=address)
            self.dicts["locations"][code] = lid
        # 学院学生
        for username, name, student_no, college_code, hardship, contact, target in STUDENT_ROWS:
            uid = self._create_user(username, name, pw, "STUDENT")
            self.users[username] = uid
            status = "PENDING" if target in ("PENDING", "RETURNED") else "APPROVED"
            student_id = self.s.put("student", user_id=uid,
                                    student_no=student_no if status == "APPROVED" else None,
                                    real_name=name, college_id=self.dicts["colleges"][college_code] if status == "APPROVED" else None,
                                    contact=contact, qualification_status=status, is_hardship=hardship if status == "APPROVED" else False)
            if target == "APPROVED":
                verified = self.s.put("student_verification", student_id=student_id, revision_no=1,
                                      submitted_name=name, submitted_student_no=student_no,
                                      submitted_college_id=self.dicts["colleges"][college_code], status="APPROVED",
                                      submitted_at=NOW - dt.timedelta(days=20),
                                      reviewed_by_id=self.users["center"], reviewed_at=NOW - dt.timedelta(days=18),
                                      review_note="在校信息核对通过")
            elif target == "RETURNED":
                verified = self.s.put("student_verification", student_id=student_id, revision_no=1,
                                      submitted_name=name, submitted_student_no=student_no,
                                      submitted_college_id=self.dicts["colleges"][college_code], status="RETURNED",
                                      submitted_at=NOW - dt.timedelta(days=6),
                                      reviewed_by_id=self.users["center"], reviewed_at=NOW - dt.timedelta(days=4),
                                      review_note="学号与教务系统记录不一致，请核对后补交。")
            else:
                verified = self.s.put("student_verification", student_id=student_id, revision_no=1,
                                      submitted_name=name, submitted_student_no=student_no,
                                      submitted_college_id=self.dicts["colleges"][college_code], status="PENDING",
                                      submitted_at=NOW - dt.timedelta(days=1))
            self.students[username] = dict(username=username, name=name, user_id=uid, student_id=student_id,
                                           student_no=student_no, college=college_code, status=target,
                                           verification_id=verified, contact=contact)
        # 用工单位
        for username, unit_name, unit_type, contact_name, contact_phone, target in UNITS:
            uid = self._create_user(username, contact_name, pw, "EMPLOYER")
            self.users[username] = uid
            unit_id = self.s.put("employer_unit", name=unit_name, unit_type_id=self._unit_type_id(unit_type),
                                 contact_name=contact_name, contact=contact_phone,
                                 qualification_status=target if target != "APPROVED" else "PENDING")
            self.s.put("employer_member", unit_id=unit_id, user_id=uid, status="ACTIVE")
            proof_id = None
            if unit_type == "CAMPUS_MERCHANT":
                content = png_bytes()
                key = str(uuid.uuid4())
                target_dir = self.settings["files_dir"]
                target_dir.mkdir(parents=True, exist_ok=True)
                (target_dir / key).write_bytes(content)
                proof_id = self.s.put("stored_file", storage_key=key, original_name="经营证明示例.png",
                                      content_type="image/png", size_bytes=len(content),
                                      sha256=hashlib.sha256(content).digest(), purpose="UNIT_PROOF", uploaded_by_id=uid)
            if target == "APPROVED":
                verified = self.s.put("unit_verification", unit_id=unit_id, revision_no=1,
                                      submitted_name=unit_name, submitted_unit_type_id=self._unit_type_id(unit_type),
                                      submitted_contact_name=contact_name, submitted_contact=contact_phone,
                                      proof_file_id=proof_id, status="APPROVED", submitted_by_id=uid,
                                      submitted_at=NOW - dt.timedelta(days=30),
                                      reviewed_by_id=self.users["center"], reviewed_at=NOW - dt.timedelta(days=27),
                                      review_note="入驻材料齐全，审核通过")
                self.s.update("employer_unit", "id=%s", (unit_id,), qualification_status="APPROVED")
            elif target == "RETURNED":
                verified = self.s.put("unit_verification", unit_id=unit_id, revision_no=1,
                                      submitted_name=unit_name, submitted_unit_type_id=self._unit_type_id(unit_type),
                                      submitted_contact_name=contact_name, submitted_contact=contact_phone,
                                      proof_file_id=proof_id, status="RETURNED", submitted_by_id=uid,
                                      submitted_at=NOW - dt.timedelta(days=5),
                                      reviewed_by_id=self.users["center"], reviewed_at=NOW - dt.timedelta(days=3),
                                      review_note="经营证明照片模糊，请重新上传清晰的营业执照。")
            else:
                verified = self.s.put("unit_verification", unit_id=unit_id, revision_no=1,
                                      submitted_name=unit_name, submitted_unit_type_id=self._unit_type_id(unit_type),
                                      submitted_contact_name=contact_name, submitted_contact=contact_phone,
                                      proof_file_id=proof_id, status="PENDING", submitted_by_id=uid,
                                      submitted_at=NOW - dt.timedelta(days=1))
            self.employers[username] = dict(username=username, name=unit_name, unit_type=unit_type, user_id=uid,
                                            unit_id=unit_id, contact_name=contact_name, contact_phone=contact_phone,
                                            status=target, verification_id=verified)
        self.s.commit()

    def _unit_type_id(self, code: str) -> int:
        return self.s.scalar("SELECT id FROM sys_dict_item WHERE dict_code='UNIT_TYPE' AND item_code=%s", (code,))

    def _create_user(self, username: str, display: str, pw_hash: str, role: str) -> int:
        uid = self.s.put("sys_user", username=username, password_hash=pw_hash, display_name=display,
                         status="ACTIVE", session_version=0)
        role_id = self.s.scalar("SELECT id FROM sys_role WHERE role_code=%s", (role,))
        self.s.put("sys_user_role", user_id=uid, role_id=role_id)
        return uid

    # ------------------------------------------------------------------
    def seed_posts(self):
        for spec in POST_SPECS:
            employer = self.employers[spec["unit"]]
            status = spec["status"]
            post_id = self.s.put("job_post", unit_id=employer["unit_id"], post_no="TMP-" + uuid.uuid4().hex[:16],
                                 title=spec["title"],
                                 category_id=self.dicts["post-categories"][spec["category"]],
                                 description=spec["desc"], requirements=spec["req"], status="DRAFT",
                                 active_terms_id=None, published_at=None, row_version=1)
            post_no = f"P{post_id:010d}"
            self.s.update("job_post", "id=%s", (post_id,), post_no=post_no)
            terms_status = {"PUBLISHED": "APPROVED", "UNPUBLISHED": "APPROVED", "PENDING_REVIEW": "PENDING",
                            "RETURNED": "RETURNED", "DRAFT": "DRAFT"}[status]
            amount, rule, threshold = (spec["subsidy"] if spec["subsidy"] else ("0.00", None, None))
            submitted_at = NOW - dt.timedelta(days=40) if terms_status != "DRAFT" else None
            reviewed_at = NOW - dt.timedelta(days=38) if terms_status in ("APPROVED", "RETURNED") else None
            review_note = "岗位条件不符合要求，请调整时薪与班次后重新送审。" if terms_status == "RETURNED" else None
            subsidy_json = None
            if spec["subsidy"]:
                subsidy_json = {"amount": amount, "condition": rule}
                if threshold is not None:
                    subsidy_json["thresholdMinutes"] = threshold
            snapshot = None
            if submitted_at is not None:
                snapshot = json.dumps({
                    "title": spec["title"],
                    "categoryId": str(self.dicts["post-categories"][spec["category"]]),
                    "description": spec["desc"],
                    "eligibility": spec["req"],
                    "locationId": str(self.dicts["locations"][spec["loc"]]),
                    "hourlyRate": spec["rate"],
                    "subsidy": subsidy_json,
                }, ensure_ascii=False)
            terms_id = self.s.put("job_terms", post_id=post_id, revision_no=1, review_type="INITIAL",
                                  location_version_id=self.dicts["locations"][spec["loc"]],
                                  wage_rate_id=self.s.scalar("SELECT id FROM wage_rate WHERE rate_code=%s AND revision_no=1",
                                                             ("RATE_B" if spec["rate"] == "20.00" else "RATE_A",)),
                                  hourly_rate=spec["rate"], subsidy_amount=amount,
                                  subsidy_rule=rule, subsidy_min_minutes=threshold,
                                  is_hardship_priority=spec["hardship"], status=terms_status,
                                  proposal_snapshot_json=snapshot,
                                  submitted_by_id=employer["user_id"] if submitted_at else None,
                                  submitted_at=submitted_at,
                                  reviewed_by_id=self.users["center"] if reviewed_at else None,
                                  reviewed_at=reviewed_at, review_note=review_note)
            if terms_status == "APPROVED":
                self.s.update("job_post", "id=%s", (post_id,), active_terms_id=terms_id)
            published_at = NOW - dt.timedelta(days=37) if status in ("PUBLISHED", "UNPUBLISHED") else None
            if published_at:
                self.s.update("job_post", "id=%s", (post_id,), published_at=published_at)
            if status in ("PUBLISHED", "UNPUBLISHED", "PENDING_REVIEW"):
                self.s.update("job_post", "id=%s", (post_id,), status=status)
            self.posts[spec["key"]] = dict(post_id=post_id, terms_id=terms_id, unit=spec["unit"],
                                           rate=spec["rate"], title=spec["title"], status=status,
                                           subsidy=spec["subsidy"])
        self.s.commit()

    # ------------------------------------------------------------------
    @staticmethod
    def _shift_label(post_key: str, index: int) -> str:
        return f"{post_key}#{index}"

    def add_shift(self, post_key: str, label: str, start: dt.datetime, end: dt.datetime, capacity: int,
                  deadline: dt.datetime | None = None, status: str = "SCHEDULED",
                  cancelled_by: int | None = None, cancel_reason: str | None = None) -> dict:
        post = self.posts[post_key]
        if deadline is None:
            deadline = start - dt.timedelta(days=1)
        shift_id = self.s.put("job_shift", post_id=post["post_id"], start_at=start, end_at=end,
                              apply_deadline_at=deadline, capacity=capacity, status=status,
                              cancelled_by_id=cancelled_by, cancelled_at=NOW - dt.timedelta(days=1) if status == "CANCELLED" else None,
                              cancel_reason=cancel_reason)
        info = dict(shift_id=shift_id, post_key=post_key, post_id=post["post_id"], unit=post["unit"],
                    terms_id=post["terms_id"], start=start, end=end, capacity=capacity, label=label,
                    status=status)
        self.shifts[label] = info
        return info

    def seed_future_shifts(self):
        day0 = NOW.replace(hour=0, minute=0, second=0, microsecond=0)

        def future(days: int, hour: int, minute: int = 0) -> dt.datetime:
            return day0 + dt.timedelta(days=days) + dt.timedelta(hours=hour, minutes=minute)

        self.add_shift("lib_guide", "L1", future(4, 9), future(4, 11), 2)
        self.add_shift("lib_guide", "L2", future(5, 14), future(5, 16), 1)
        self.add_shift("lib_guide", "L3", future(6, 18), future(6, 20), 1)
        self.add_shift("lib_guide", "L4", future(8, 9), future(8, 11), 2)
        self.add_shift("lib_guide", "L5", future(11, 9), future(11, 11), 1, status="CANCELLED",
                       cancelled_by=self.employers["emp01"]["user_id"], cancel_reason="场地临时维修，班次取消")
        self.add_shift("lib_night", "N1", future(7, 18, 30), future(7, 21, 30), 2)
        self.add_shift("lib_night", "N2", future(9, 18, 30), future(9, 21, 30), 1)
        self.add_shift("canteen_window", "C1", future(4, 11), future(4, 13), 2)
        self.add_shift("canteen_window", "C2", future(5, 11), future(5, 13), 1)
        self.add_shift("canteen_window", "C3", future(6, 17), future(6, 19), 1)
        self.add_shift("canteen_kitchen", "K1", future(6, 8), future(6, 11), 2)
        self.add_shift("lab_ops", "O1", future(5, 18), future(5, 21), 1)
        self.add_shift("lab_ops", "O2", future(7, 18), future(7, 21), 2)
        self.add_shift("office_guide", "F1", future(4, 8, 30), future(4, 11, 30), 2)
        self.add_shift("office_guide", "F2", future(6, 14), future(6, 17), 1)
        self.add_shift("gym_equipment", "G1", future(5, 15), future(5, 18), 2)
        self.add_shift("gym_equipment", "G2", future(8, 15), future(8, 18), 1)
        self.add_shift("conference_setup", "V1", future(9, 8), future(9, 12), 2)
        self.add_shift("conference_setup", "V2", future(10, 8), future(10, 12), 1)

    # ------------------------------------------------------------------
    def add_application(self, shift: dict, student: dict, kind: str, status: str,
                        created: dt.datetime | None = None, reviewed_by: int | None = None,
                        reviewed_at: dt.datetime | None = None, note: str | None = None,
                        close_reason: str | None = None) -> int:
        created = created or (NOW - dt.timedelta(days=2))
        app_id = self.s.put("shift_application", shift_id=shift["shift_id"], student_id=student["student_id"],
                            kind=kind, status=status, apply_note=note, reviewed_by_id=reviewed_by,
                            reviewed_at=reviewed_at, close_reason=close_reason, created_at=created,
                            updated_at=reviewed_at or created)
        self.app_count += 1
        return app_id

    def add_assignment(self, shift: dict, student: dict, kind: str = "REGULAR", hired_by: int | None = None,
                       hired_at: dt.datetime | None = None, status: str = "ACTIVE",
                       source_kind: str | None = None, created: dt.datetime | None = None) -> dict:
        shift_post = self.posts[shift["post_key"]]
        hired_by = hired_by or self.employers[shift["unit"]]["user_id"]
        hired_at = hired_at or (shift["start"] - dt.timedelta(days=2))
        if status == "ACTIVE":
            app_status = "HIRED"
            reviewed_at = hired_at
        else:
            app_status = kind if kind != "REGULAR" else "CLOSED"
            reviewed_at = hired_at
        app_id = self.add_application(shift, student, kind, app_status, created=created or (hired_at - dt.timedelta(hours=4)),
                                      reviewed_by=hired_by, reviewed_at=reviewed_at)
        assignment_id = self.s.put("shift_assignment", shift_id=shift["shift_id"], student_id=student["student_id"],
                                   application_id=app_id, terms_id=shift["terms_id"], status=status,
                                   source_kind=source_kind or kind, hired_by_id=hired_by, hired_at=hired_at)
        attendance_id = self.s.put("attendance_case", assignment_id=assignment_id, status="PENDING",
                                   is_late=False, is_early_leave=False, is_missing_in=False, is_missing_out=False)
        self.assignment_count += 1
        return dict(assignment_id=assignment_id, application_id=app_id, attendance_id=attendance_id,
                    shift_id=shift["shift_id"], post_key=shift["post_key"], student=student,
                    unit=self.employers[shift["unit"]], start=shift["start"], end=shift["end"],
                    terms_id=shift["terms_id"], app_id=app_id)

    # ------------------------------------------------------------------
    def _apply_attendance(self, record: dict, mode: str) -> dict:
        """按模式写入 punch/correction/location_review 与考勤状态，返回出勤信息。"""
        attendance_id = record["attendance_id"]
        start, end = record["start"], record["end"]
        assignment_id = record["assignment_id"]
        student = record["student"]
        employer = record["unit"]
        info = dict(status="VERIFIED", verified_in=start, verified_out=end, late=False, early=False,
                    missing_in=False, missing_out=False, abnormal=None, punch_in=None, punch_out=None)

        def punch(action: str, at: dt.datetime, loc_status: str = "LOCATED"):
            self.s.put("attendance_punch", attendance_id=attendance_id, location_id=None,
                       location_status=loc_status, action=action, punched_at=at)

        if mode in ("on_time", "locked_extra"):
            punch("CHECK_IN", start); punch("CHECK_OUT", end)
        elif mode == "late":
            info.update(late=True)
            punch("CHECK_IN", start + dt.timedelta(minutes=8)); punch("CHECK_OUT", end)
            info["verified_in"] = start + dt.timedelta(minutes=8)
        elif mode == "early":
            info.update(early=True)
            punch("CHECK_IN", start); punch("CHECK_OUT", end - dt.timedelta(minutes=10))
            info["verified_out"] = end - dt.timedelta(minutes=10)
        elif mode in ("abnormal_in_reviewed", "abnormal_in_pending"):
            info["abnormal"] = "DENIED"
            punch("CHECK_IN", start, "DENIED"); punch("CHECK_OUT", end)
            if mode == "abnormal_in_reviewed":
                self.s.put("attendance_location_review", attendance_id=attendance_id,
                           reviewed_by_id=employer["user_id"], reviewed_at=end + dt.timedelta(hours=2),
                           opinion="学生已说明定位被拒绝，现场核实到岗情况属实。")
        elif mode in ("abnormal_out_reviewed", "abnormal_out_pending"):
            info["abnormal"] = "TIMEOUT"
            punch("CHECK_IN", start); punch("CHECK_OUT", end, "TIMEOUT")
            if mode == "abnormal_out_reviewed":
                self.s.put("attendance_location_review", attendance_id=attendance_id,
                           reviewed_by_id=employer["user_id"], reviewed_at=end + dt.timedelta(hours=2),
                           opinion="签退时定位超时，经现场核实正常签退。")
        elif mode in ("missing_out_pending", "missing_out_approved", "missing_out_rejected"):
            punch("CHECK_IN", start)
            info.update(missing_out=True)
            correction_status = {"missing_out_pending": "PENDING", "missing_out_approved": "APPROVED",
                                 "missing_out_rejected": "REJECTED"}[mode]
            occurred = end - dt.timedelta(minutes=5)
            correction_id = self.s.put("attendance_correction", attendance_id=attendance_id,
                                       submitted_by_id=student["user_id"], action="CHECK_OUT", occurred_at=occurred,
                                       request_reason="下班时手机没电，未能及时签退，申请补签。",
                                       status=correction_status, submitted_at=end + dt.timedelta(hours=1, minutes=10),
                                       reviewed_by_id=employer["user_id"] if correction_status != "PENDING" else None,
                                       reviewed_at=end + dt.timedelta(hours=3) if correction_status != "PENDING" else None,
                                       review_note="现场记录与班次一致，补签通过。" if correction_status == "APPROVED"
                                       else ("补签时间与现场签到表不符，请重新填报。" if correction_status == "REJECTED" else None))
            record["correction_id"] = correction_id
            if mode == "missing_out_approved":
                info.update(status="VERIFIED", verified_out=occurred, missing_out=False)
            else:
                info.update(status="NEEDS_REVIEW", verified_out=None)
        elif mode == "partial":
            punch("CHECK_IN", start + dt.timedelta(minutes=5))
            info.update(status="PARTIAL", verified_out=None, late=True)
        elif mode == "no_show":
            info.update(status="NO_SHOW", verified_in=None, verified_out=None)
            self.s.update("attendance_case", "id=%s", (attendance_id,), status="NO_SHOW",
                          resolved_by_id=employer["user_id"], resolved_at=end + dt.timedelta(hours=3),
                          resolution_reason="学生未到岗且无法取得联系，按缺勤处理。")
            return info
        else:
            raise ValueError(mode)

        late = info["late"]
        early = info["early"]
        missing_in = info["missing_in"]
        missing_out = info["missing_out"]
        self.s.update("attendance_case", "id=%s", (attendance_id,), status=info["status"],
                      verified_in_at=info["verified_in"], verified_out_at=info["verified_out"],
                      is_late=late, is_early_leave=early, is_missing_in=missing_in, is_missing_out=missing_out)
        return info

    def _add_work(self, record: dict, info: dict, mode: str, extra_mode: str | None = None) -> dict:
        student = record["student"]
        unit = record["unit"]
        start, end = record["start"], record["end"]
        if info["verified_in"] and info["verified_out"]:
            lo = max(start, info["verified_in"])
            hi = min(end, info["verified_out"])
            base_minutes = int((hi - lo).total_seconds() // 60) if hi > lo else 0
        else:
            lo, hi = None, None
            base_minutes = 0
        work_month = month_start(start.date())
        self._ensure_student_month(student, work_month)
        work_id = self.s.put("work_hour", assignment_id=record["assignment_id"], student_id=student["student_id"],
                             unit_id=unit["unit_id"], work_month=work_month)
        extra_requested = 30 if extra_mode else 0
        extra_verified = 30 if extra_mode in ("unit_approve", "both_approve") else 0
        requested_extra = extra_requested
        actual = base_minutes + extra_verified
        confirmed = base_minutes + requested_extra
        status = mode
        if mode == "PENDING_STUDENT":
            student_confirmed = None; unit_audited = None; payable = None; locked_by = None; locked_at = None; lock_type = None
        elif mode == "PENDING_UNIT":
            student_confirmed = confirmed; unit_audited = None; payable = None; locked_by = None; locked_at = None; lock_type = None
        elif mode == "PENDING_CENTER":
            student_confirmed = confirmed; unit_audited = base_minutes + extra_verified
            payable = None; locked_by = None; locked_at = None; lock_type = None
        elif mode == "DISPUTED":
            student_confirmed = None; unit_audited = None; payable = None; locked_by = None; locked_at = None; lock_type = None
        elif mode == "LOCKED":
            student_confirmed = confirmed; unit_audited = base_minutes + extra_verified
            payable = actual; locked_by = self.users["center2"]; locked_at = None; lock_type = "NORMAL"
        else:
            raise ValueError(f"unsupported work mode {mode}")
        base_t = min(end + dt.timedelta(minutes=30), NOW - dt.timedelta(hours=2))
        if base_t < end:
            base_t = end + dt.timedelta(minutes=5)
        # 历史审核事件时间不能晚于当前时间
        def ev(offset_minutes: int) -> dt.datetime:
            return min(base_t + dt.timedelta(minutes=offset_minutes), NOW - dt.timedelta(minutes=5))
        if status == "LOCKED":
            locked_at = ev(20)
        verified_at = ev(0)
        insert_status = "PENDING_CENTER" if status == "LOCKED" else status
        revision_id = self.s.put("work_hour_revision", work_hour_id=work_id, revision_no=1,
                                 status=insert_status,
                                 verified_in_at=info["verified_in"], verified_out_at=info["verified_out"],
                                 base_minutes=base_minutes, requested_extra_minutes=requested_extra,
                                 verified_extra_minutes=extra_verified,
                                 student_confirmed_minutes=student_confirmed,
                                 unit_audited_minutes=unit_audited, actual_minutes=actual,
                                 payable_minutes=payable, verified_at=verified_at,
                                 locked_by_id=locked_by, locked_at=locked_at, lock_type=lock_type)
        if lo is not None and hi is not None and hi > lo:
            self.s.put("work_base_segment", work_revision_id=revision_id, start_at=lo, end_at=hi,
                       source_kind="ATTENDANCE")
        # 额外工时申报与审核
        extra_id = None
        if extra_mode:
            extra_start = end + dt.timedelta(minutes=15)
            extra_end = extra_start + dt.timedelta(minutes=30)
            extra_id = self.s.put("work_extra_request", assignment_id=record["assignment_id"],
                                  submitted_by_id=student["user_id"], start_at=extra_start, end_at=extra_end,
                                  request_reason="闭馆后整理图书并清点设备，实际延时工作约半小时。")
            self.s.put("work_extra_segment", extra_request_id=extra_id, work_revision_id=revision_id,
                       start_at=extra_start, end_at=extra_end, requested_minutes=30,
                       verified_minutes=30 if extra_mode in ("unit_approve", "both_approve") else None)
            if extra_mode in ("unit_approve", "both_approve"):
                self.s.put("work_extra_review", extra_request_id=extra_id, work_revision_id=revision_id,
                           reviewer_user_id=unit["user_id"], review_stage="UNIT", result_code="APPROVE",
                           reviewed_at=ev(10), review_note="延时工作情况属实。",
                           reviewed_intervals_json=json.dumps([
                               {"startAt": iso(extra_start), "endAt": iso(extra_end)}], ensure_ascii=False))
            if extra_mode == "unit_reject":
                self.s.put("work_extra_review", extra_request_id=extra_id, work_revision_id=revision_id,
                           reviewer_user_id=unit["user_id"], review_stage="UNIT", result_code="REJECT",
                           reviewed_at=ev(10), review_note="该时段未安排延时工作，不予核定。",
                           reviewed_intervals_json=json.dumps([], ensure_ascii=False))
            if extra_mode == "both_approve":
                self.s.put("work_extra_review", extra_request_id=extra_id, work_revision_id=revision_id,
                           reviewer_user_id=self.users["center2"], review_stage="CENTER", result_code="APPROVE",
                           reviewed_at=ev(20), review_note="复核延时分钟属实。",
                           reviewed_intervals_json=json.dumps([
                               {"startAt": iso(extra_start), "endAt": iso(extra_end)}], ensure_ascii=False))
        # 审核历史
        if status in ("PENDING_UNIT", "PENDING_CENTER", "LOCKED", "DISPUTED"):
            if status != "DISPUTED":
                self.s.put("work_review_event", work_revision_id=revision_id, action_code="STUDENT_CONFIRM",
                           actor_user_id=student["user_id"], result_code="CONFIRMED", event_at=ev(0),
                           review_note=None)
        if status in ("PENDING_CENTER", "LOCKED"):
            self.s.put("work_review_event", work_revision_id=revision_id, action_code="UNIT_AUDIT",
                       actor_user_id=unit["user_id"], result_code="SUBMITTED", event_at=ev(10),
                       review_note="已核对考勤记录。")
        if status == "LOCKED":
            self.s.put("work_review_event", work_revision_id=revision_id, action_code="CENTER_REVIEW",
                       actor_user_id=self.users["center2"], result_code="LOCKED", event_at=ev(20),
                       review_note="复核无误，锁定。")
            self.s.update("work_hour_revision", "id=%s", (revision_id,), status="LOCKED")
        if status == "DISPUTED":
            self.s.put("work_hour_objection", work_revision_id=revision_id, student_id=student["student_id"],
                       request_reason="当天实际在岗时间比签到记录更长，申请核对。", status="PENDING",
                       submitted_at=ev(0))
            self.s.put("work_review_event", work_revision_id=revision_id, action_code="WORK_DISPUTE",
                       actor_user_id=student["user_id"], result_code="OPEN", event_at=ev(0),
                       review_note="学生提出工时异议，等待用工方核实。")
        self.work_count += 1
        return dict(work_hour_id=work_id, revision_id=revision_id, assignment_id=record["assignment_id"],
                    student=student, unit=unit, status=status, base_minutes=base_minutes,
                    actual_minutes=actual, extra_mode=extra_mode, post_key=record["post_key"],
                    start=start, end=end, month=work_month)

    def _ensure_student_month(self, student: dict, month: dt.date):
        exists = self.s.one("SELECT id FROM student_month WHERE student_id=%s AND work_month=%s",
                            (student["student_id"], month))
        if exists is None:
            self.s.put("student_month", student_id=student["student_id"], work_month=month,
                       limit_rule_id=self.limit_rule_id, limit_minutes=2400)

    def historical(self, post_key: str, student_key: str, start: dt.datetime, end: dt.datetime,
                   attendance_mode: str = "on_time", work_mode: str | None = "LOCKED",
                   extra_mode: str | None = None, capacity: int = 4) -> dict:
        post = self.posts[post_key]
        label = f"hist-{post_key}-{student_key}-{start.strftime('%m%d%H%M')}-{uuid.uuid4().hex[:4]}"
        shift = self.add_shift(post_key, label, start, end, capacity)
        student = self.students[student_key]
        record = self.add_assignment(shift, student, hired_by=self.employers[post["unit"]]["user_id"],
                                     hired_at=start - dt.timedelta(days=2))
        info = self._apply_attendance(record, attendance_mode)
        record["attendance_info"] = info
        if work_mode:
            record["work"] = self._add_work(record, info, work_mode, extra_mode)
        if attendance_mode == "missing_out_pending" and record.get("correction_id"):
            record["makeup_id"] = record["correction_id"]
        return record

    # ------------------------------------------------------------------
    def seed_november(self):
        def nov(day: int, hour: int, minute: int = 0) -> dt.datetime:
            return in_month(PREV_MONTH, day, hour, minute)

        def dur(start: dt.datetime, minutes: int) -> dt.datetime:
            return start + dt.timedelta(minutes=minutes)

        specs = [
            ("lib_guide", "stu01", nov(3, 9), 120, "on_time", "LOCKED", None),
            ("lib_guide", "stu01", nov(5, 9), 120, "on_time", "LOCKED", None),
            ("canteen_window", "stu01", nov(10, 11), 120, "on_time", "LOCKED", None),
            ("lab_ops", "stu02", nov(4, 18), 180, "on_time", "LOCKED", None),
            ("lab_ops", "stu02", nov(11, 18), 180, "on_time", "LOCKED", None),
            ("gym_equipment", "stu02", nov(14, 15), 180, "on_time", "LOCKED", None),
            ("lab_ops", "stu03", nov(6, 18), 180, "on_time", "LOCKED", None),
            ("office_guide", "stu03", nov(12, 8, 30), 180, "on_time", "LOCKED", None),
            ("office_guide", "stu04", nov(7, 8, 30), 180, "on_time", "LOCKED", None),
            ("office_guide", "stu04", nov(13, 14), 180, "on_time", "LOCKED", None),
            ("conference_setup", "stu05", nov(8, 8), 240, "on_time", "LOCKED", None),
            ("lib_guide", "stu06", nov(9, 9), 120, "on_time", "LOCKED", None),
            ("canteen_window", "stu06", nov(11, 11), 120, "on_time", "LOCKED", None),
            ("lab_ops", "stu07", nov(3, 18), 180, "on_time", "LOCKED", None),
            ("lab_ops", "stu07", nov(10, 18), 180, "on_time", "LOCKED", None),
            ("lab_ops", "stu07", nov(17, 18), 180, "on_time", "LOCKED", None),
            ("lab_ops", "stu07", nov(24, 18), 180, "on_time", "LOCKED", None),
        ]
        for post_key, student_key, start, minutes, att, work, extra in specs:
            self.historical(post_key, student_key, start, dur(start, minutes), att, work, extra)
        self.s.commit()

    def seed_december(self):
        def dec(day: int, hour: int, minute: int = 0) -> dt.datetime:
            return in_month(MONTH, day, hour, minute)

        def dur(start: dt.datetime, minutes: int) -> dt.datetime:
            return start + dt.timedelta(minutes=minutes)

        specs = [
            # stu01：覆盖待学生确认、待单位审核、待中心复核、锁定、异议中
            ("lib_guide", "stu01", dec(3, 9), 120, "on_time", "PENDING_STUDENT", None),
            ("lib_guide", "stu01", dec(10, 9), 120, "on_time", "PENDING_UNIT", None),
            ("canteen_window", "stu01", dec(8, 11), 120, "on_time", "PENDING_CENTER", "unit_approve"),
            ("canteen_window", "stu01", dec(15, 11), 120, "on_time", "LOCKED", None),
            ("lib_guide", "stu01", dec(17, 9), 120, "late", "DISPUTED", None),
            ("canteen_window", "stu01", dec(18, 11), 120, "missing_out_pending", None, None),
            ("lib_guide", "stu01", dec(24, 9), 120, "abnormal_in_pending", "LOCKED", None),
            # stu02：跨单位，全部锁定，可出单并申诉
            ("lab_ops", "stu02", dec(4, 18), 180, "on_time", "LOCKED", None),
            ("gym_equipment", "stu02", dec(12, 15), 180, "on_time", "LOCKED", None),
            ("lab_ops", "stu02", dec(18, 18), 180, "abnormal_in_reviewed", "LOCKED", None),
            # stu03：全部锁定，出单草稿
            ("lab_ops", "stu03", dec(5, 18), 180, "on_time", "LOCKED", None),
            ("office_guide", "stu03", dec(11, 8, 30), 180, "on_time", "LOCKED", None),
            # stu04：全部锁定，出单公示；后续追加调整申诉
            ("office_guide", "stu04", dec(9, 8, 30), 180, "on_time", "LOCKED", None),
            # stu05：定位异常待核实
            ("conference_setup", "stu05", dec(6, 8), 240, "abnormal_out_pending", "LOCKED", None),
            # stu06：缺勤、补签通过/驳回、待学生确认且有额外工时申报
            ("lib_guide", "stu06", dec(7, 9), 120, "no_show", "PENDING_STUDENT", None),
            ("canteen_window", "stu06", dec(13, 11), 120, "missing_out_approved", "PENDING_STUDENT", None),
            ("lib_guide", "stu06", dec(14, 9), 120, "missing_out_rejected", None, None),
            ("canteen_window", "stu06", dec(19, 11), 120, "on_time", "PENDING_STUDENT", "requested"),
            # stu08：锁定，出单公示后维持原结算
            ("canteen_window", "stu08", dec(2, 11), 120, "on_time", "LOCKED", None),
            ("canteen_window", "stu08", dec(9, 11), 120, "on_time", "LOCKED", "both_approve"),
        ]
        self.dec_records: list[dict] = []
        for post_key, student_key, start, minutes, att, work, extra in specs:
            rec = self.historical(post_key, student_key, start, dur(start, minutes), att, work, extra)
            self.dec_records.append(rec)
        # 今天正在进行的班次（部分打卡），用于展示 PARTIAL 状态
        today_start = NOW.replace(hour=10, minute=0, second=0, microsecond=0)
        if today_start < NOW:
            self.historical("canteen_window", "stu01", today_start, today_start + dt.timedelta(minutes=60),
                            "partial", None)
        self.s.commit()

    def seed_overtime(self):
        """stu07 本月班次超过 40 小时，进入待用工方裁定。"""
        student = self.students["stu07"]
        post_key = "canteen_window"
        post = self.posts[post_key]
        unit = self.employers[post["unit"]]
        work_month = MONTH
        self._ensure_student_month(student, work_month)
        records = []
        for day in range(1, 22):
            start = in_month(MONTH, day, 11)
            end = start + dt.timedelta(minutes=120)
            label = f"ot-{post_key}-{day}"
            shift = self.add_shift(post_key, label, start, end, 4)
            rec = self.add_assignment(shift, student, hired_by=unit["user_id"], hired_at=start - dt.timedelta(days=2))
            info = self._apply_attendance(rec, "on_time")
            work_id = self.s.put("work_hour", assignment_id=rec["assignment_id"], student_id=student["student_id"],
                                 unit_id=unit["unit_id"], work_month=work_month)
            base_t = min(end + dt.timedelta(minutes=30), NOW - dt.timedelta(hours=2))
            if base_t < end:
                base_t = end + dt.timedelta(minutes=5)
            rec["overtime"] = dict(work_id=work_id, base_t=base_t)
            records.append(rec)
            self.work_count += 1
        # 前 20 个先正常锁定（rev1 LOCKED），再因超额重开为 rev2 OVERTIME_PENDING
        for index, rec in enumerate(records):
            student_id = student["student_id"]
            base_t = rec["overtime"]["base_t"]
            start, end = rec["start"], rec["end"]
            work_id = rec["overtime"]["work_id"]
            if index < 20:
                rev1 = self.s.put("work_hour_revision", work_hour_id=work_id, revision_no=1, status="PENDING_CENTER",
                                  verified_in_at=start, verified_out_at=end, base_minutes=120,
                                  requested_extra_minutes=0, verified_extra_minutes=0,
                                  student_confirmed_minutes=120, unit_audited_minutes=120, actual_minutes=120,
                                  payable_minutes=120, verified_at=base_t + dt.timedelta(minutes=20))
                self.s.put("work_base_segment", work_revision_id=rev1, start_at=start, end_at=end, source_kind="ATTENDANCE")
                for action, actor, result, offset in (
                        ("STUDENT_CONFIRM", student["user_id"], "CONFIRMED", 0),
                        ("UNIT_AUDIT", unit["user_id"], "SUBMITTED", 10),
                        ("CENTER_REVIEW", self.users["center2"], "LOCKED", 20)):
                    self.s.put("work_review_event", work_revision_id=rev1, action_code=action,
                               actor_user_id=actor, result_code=result,
                               event_at=base_t + dt.timedelta(minutes=offset))
                self.s.update("work_hour_revision", "id=%s", (rev1,), status="LOCKED",
                              locked_by_id=self.users["center2"],
                              locked_at=base_t + dt.timedelta(minutes=20), lock_type="NORMAL")
                rev2 = self.s.put("work_hour_revision", work_hour_id=work_id, revision_no=2,
                                  status="OVERTIME_PENDING", verified_in_at=start, verified_out_at=end,
                                  base_minutes=120, requested_extra_minutes=0, verified_extra_minutes=0,
                                  student_confirmed_minutes=120, unit_audited_minutes=120, actual_minutes=120,
                                  verified_at=base_t + dt.timedelta(minutes=20))
                self.s.put("work_base_segment", work_revision_id=rev2, start_at=start, end_at=end, source_kind="ATTENDANCE")
                self.s.put("work_review_event", work_revision_id=rev2, action_code="OVERTIME_REOPEN",
                           actor_user_id=self.users["center2"], result_code="OVERTIME_PENDING",
                           event_at=base_t + dt.timedelta(minutes=25),
                           review_note="月度实绩超额，原核定版本已保留，进入超额计薪裁定。")
            else:
                # 第 21 个班次：中心复核时累计超过 40 小时，直接进入 OVERTIME_PENDING
                rev = self.s.put("work_hour_revision", work_hour_id=work_id, revision_no=1,
                                 status="OVERTIME_PENDING", verified_in_at=start, verified_out_at=end,
                                 base_minutes=120, requested_extra_minutes=0, verified_extra_minutes=0,
                                 student_confirmed_minutes=120, unit_audited_minutes=120, actual_minutes=120,
                                 verified_at=base_t + dt.timedelta(minutes=20))
                self.s.put("work_base_segment", work_revision_id=rev, start_at=start, end_at=end, source_kind="ATTENDANCE")
                for action, actor, result, offset in (
                        ("STUDENT_CONFIRM", student["user_id"], "CONFIRMED", 0),
                        ("UNIT_AUDIT", unit["user_id"], "SUBMITTED", 10),
                        ("OVERTIME_OPEN", self.users["center2"], "OVERTIME_PENDING", 25)):
                    self.s.put("work_review_event", work_revision_id=rev, action_code=action,
                               actor_user_id=actor, result_code=result,
                               event_at=base_t + dt.timedelta(minutes=offset),
                               review_note="月度实绩超额，保留全部实作记录，待用工方裁定计薪。"
                               if action == "OVERTIME_OPEN" else None)
        student_month_id = self.s.scalar("SELECT id FROM student_month WHERE student_id=%s AND work_month=%s",
                                         (student["student_id"], work_month))
        case_id = self.s.put("overtime_case", student_month_id=student_month_id, unit_id=unit["unit_id"],
                             round_no=1, status="PENDING")
        self.overtime_case_id = case_id
        self.overtime_records = records
        self.s.commit()

    # ------------------------------------------------------------------
    def seed_future_activity(self):
        users = self.employers
        # 未来班次：已录用、待审核、候补、邀请、请假、调班
        # L1：待审核报名
        for key in ("stu01", "stu02", "stu03"):
            self.add_application(self.shifts["L1"], self.students[key], "REGULAR", "PENDING",
                                 created=NOW - dt.timedelta(hours=3), note="可按时到岗，希望参与图书整理。")
        # L2：stu01 录用并请假待审；stu02、stu03 候补
        rec = self.add_assignment(self.shifts["L2"], self.students["stu01"])
        leave_id = self.s.put("shift_leave_request", assignment_id=rec["assignment_id"],
                              request_reason="当天下午有课程考试，无法到岗，申请请假。", status="PENDING",
                              submitted_at=NOW - dt.timedelta(hours=2))
        self.leave_pending_id = leave_id
        self.leave_pending_assignment = rec["assignment_id"]
        self.add_application(self.shifts["L2"], self.students["stu02"], "WAITLIST", "WAITLISTED",
                             created=NOW - dt.timedelta(hours=1), note="愿意候补。")
        self.add_application(self.shifts["L2"], self.students["stu03"], "WAITLIST", "WAITLISTED",
                             created=NOW - dt.timedelta(minutes=50), note="愿意候补。")
        # L3：一条待审、一条撤回
        self.add_application(self.shifts["L3"], self.students["stu02"], "REGULAR", "PENDING",
                             created=NOW - dt.timedelta(hours=5))
        self.add_application(self.shifts["L3"], self.students["stu03"], "REGULAR", "WITHDRAWN",
                             created=NOW - dt.timedelta(hours=6), reviewed_by=None, reviewed_at=NOW - dt.timedelta(hours=4),
                             close_reason="学生主动撤回")
        # L4：stu04 录用，stu05 候补并收到补位邀请；stu04 调班申请待学生确认
        rec4 = self.add_assignment(self.shifts["L4"], self.students["stu04"])
        app5 = self.add_application(self.shifts["L4"], self.students["stu05"], "WAITLIST", "WAITLISTED",
                                    created=NOW - dt.timedelta(days=1))
        inv_id = self.s.put("waitlist_invitation", application_id=app5, status="PENDING",
                            invited_by_id=users["emp01"]["user_id"], invited_at=NOW - dt.timedelta(hours=1),
                            expires_at=self.shifts["L4"]["start"])
        self.invitation_pending_id = inv_id
        self.add_change(self.shifts["L4"], rec4["assignment_id"], self.shifts["L1"], "PENDING",
                        reason="学生当天有临时安排，申请调到 L1 班次。", expires=self.shifts["L4"]["start"])
        # N1：stu06 录用；stu07 待审
        rec_n1 = self.add_assignment(self.shifts["N1"], self.students["stu06"])
        self.add_application(self.shifts["N1"], self.students["stu07"], "REGULAR", "PENDING",
                             created=NOW - dt.timedelta(hours=4))
        self.add_change(self.shifts["N1"], rec_n1["assignment_id"], self.shifts["N2"], "DECLINED",
                        reason="临时需要调整到次日班次。", expires=self.shifts["N1"]["start"],
                        responded_at=NOW - dt.timedelta(hours=1), response_note="学生拒绝调班")
        # C1：stu06 录用；stu04、stu05 待审
        self.add_assignment(self.shifts["C1"], self.students["stu06"])
        for key in ("stu04", "stu05"):
            self.add_application(self.shifts["C1"], self.students[key], "REGULAR", "PENDING",
                                 created=NOW - dt.timedelta(hours=3))
        # C2：stu07 录用；stu08 候补
        self.add_assignment(self.shifts["C2"], self.students["stu07"])
        self.add_application(self.shifts["C2"], self.students["stu08"], "WAITLIST", "WAITLISTED",
                             created=NOW - dt.timedelta(hours=2))
        # C3：stu12 待审
        self.add_application(self.shifts["C3"], self.students["stu12"], "REGULAR", "PENDING",
                             created=NOW - dt.timedelta(hours=1))
        # K1：stu01、stu08 待审
        for key in ("stu01", "stu08"):
            self.add_application(self.shifts["K1"], self.students[key], "REGULAR", "PENDING",
                                 created=NOW - dt.timedelta(hours=2))
        # O1：stu02 待审
        self.add_application(self.shifts["O1"], self.students["stu02"], "REGULAR", "PENDING",
                             created=NOW - dt.timedelta(hours=2))
        # O2：stu06 录用；stu03 待审
        self.add_assignment(self.shifts["O2"], self.students["stu06"])
        self.add_application(self.shifts["O2"], self.students["stu03"], "REGULAR", "PENDING",
                             created=NOW - dt.timedelta(hours=2))
        # F1：stu12、stu05 待审
        for key in ("stu12", "stu05"):
            self.add_application(self.shifts["F1"], self.students[key], "REGULAR", "PENDING",
                                 created=NOW - dt.timedelta(hours=2))
        # F2：stu04 录用并请假被驳回
        rec_f2 = self.add_assignment(self.shifts["F2"], self.students["stu04"])
        leave_rej = self.s.put("shift_leave_request", assignment_id=rec_f2["assignment_id"],
                               request_reason="希望调休一天。", status="REJECTED",
                               submitted_at=NOW - dt.timedelta(days=1),
                               reviewed_by_id=users["emp04"]["user_id"], reviewed_at=NOW - dt.timedelta(hours=20),
                               review_note="当天行政大厅人手紧张，请假不予批准。")
        self.leave_rejected_id = leave_rej
        # G1：stu05 待审
        self.add_application(self.shifts["G1"], self.students["stu05"], "REGULAR", "PENDING",
                             created=NOW - dt.timedelta(hours=2))
        # G2：stu08 录用
        self.add_assignment(self.shifts["G2"], self.students["stu08"])
        # V1：stu01 录用并请假待审；stu02 待审
        rec_v1 = self.add_assignment(self.shifts["V1"], self.students["stu01"])
        self.add_application(self.shifts["V1"], self.students["stu02"], "REGULAR", "PENDING",
                             created=NOW - dt.timedelta(hours=2))
        self.leave_pending2_id = self.s.put("shift_leave_request", assignment_id=rec_v1["assignment_id"],
                                            request_reason="周末需要参加学科竞赛，申请请假。", status="PENDING",
                                            submitted_at=NOW - dt.timedelta(hours=1))
        self.leave_pending2_assignment = rec_v1["assignment_id"]
        # V2：stu03 录用
        self.add_assignment(self.shifts["V2"], self.students["stu03"])
        self.s.commit()

    def add_change(self, source_shift: dict, assignment_id: int, target_shift: dict, status: str,
                   reason: str, expires: dt.datetime, responded_at: dt.datetime | None = None,
                   response_note: str | None = None) -> int:
        request_id = self.s.put("shift_change_request", source_assignment_id=assignment_id,
                                target_shift_id=target_shift["shift_id"],
                                requested_by_id=self.employers[source_shift["unit"]]["user_id"],
                                request_reason=reason, status=status, expires_at=expires,
                                responded_at=responded_at, response_note=response_note)
        return request_id

    # ------------------------------------------------------------------
    def seed_settlements(self, admin: Client, center: Client):
        self.center = center
        prev_key = PREV_MONTH.strftime("%Y-%m")
        month_key = MONTH.strftime("%Y-%m")
        nov_students = ["stu01", "stu02", "stu03", "stu04", "stu05", "stu06", "stu07"]
        bills = {}
        for key in nov_students:
            student = self.students[key]
            res = center.post(f"/settlements/{prev_key}/generate", {"studentIds": [student["student_id"]]})
            item = next((x for x in res if x["key"] == str(student["student_id"])), None)
            if not item or item["code"] != "OK":
                raise RuntimeError(f"生成 {key} {prev_key} 月单失败: {res}")
            bill = item["data"]
            bills[(key, prev_key)] = bill
            pub = center.post(f"/settlements/{prev_key}/publish", {
                "targets": [{"kind": "STATEMENT", "id": bill["statementId"]}],
                "appealPeriodDays": 5})
            pub_item = next((x for x in pub if x["key"] == bill["statementId"]), None)
            if not pub_item or pub_item["code"] != "OK":
                raise RuntimeError(f"公示 {key} {prev_key} 月单失败: {pub}")
            posting_id = pub_item["data"]["publicationId"]
            # 让公示期结束，再定稿
            self.s.execute(
                "UPDATE settlement_posting SET published_at=%s, appeal_deadline_at=%s WHERE id=%s",
                (u(NOW - dt.timedelta(days=10)), u(NOW - dt.timedelta(days=5)), int(posting_id)))
            self.s.commit()
            fin = center.post(f"/settlements/{prev_key}/finalize", {
                "targets": [{"kind": "STATEMENT", "id": bill["statementId"]}]})
            fin_item = next((x for x in fin if x["key"] == bill["statementId"]), None)
            if not fin_item or fin_item["code"] != "OK":
                raise RuntimeError(f"定稿 {key} {prev_key} 月单失败: {fin}")
            bills[(key, prev_key)] = center.get(f"/settlement-statements/{bill['statementId']}")
        self.nov_bills = bills

        # 往月补结：stu03 定稿后新增一个已锁定班次
        extra = self.historical("office_guide", "stu03", in_month(PREV_MONTH, 26, 14), in_month(PREV_MONTH, 26, 17),
                                "on_time", "LOCKED", None)
        extra_nov = extra["work"]
        self.s.commit()
        bill = bills[("stu03", prev_key)]
        supplement = center.post(f"/center/settlements/{bill['statementId']}/supplements", {
            "workHourRevisionIds": [str(extra_nov["revision_id"])], "reason": "上月漏计的行政大厅引导班次，补结处理。"})
        pub = center.post(f"/settlements/{prev_key}/publish", {
            "targets": [{"kind": "SUPPLEMENT", "id": supplement["supplementId"]}], "appealPeriodDays": 3})
        if not pub or pub[0]["code"] != "OK":
            raise RuntimeError(f"补结公示失败: {pub}")
        self.supplement_id = supplement["supplementId"]
        self.s.commit()
        print("  November bills finalized; supplement published")

        # 本月：
        # stu03 -> 草稿
        student = self.students["stu03"]
        res = center.post(f"/settlements/{month_key}/generate", {"studentIds": [student["student_id"]]})
        if res[0]["code"] != "OK":
            raise RuntimeError(f"生成 stu03 本月草稿失败: {res}")
        self.dec_bill_stu03 = res[0]["data"]["statementId"]
        # stu05 -> 草稿
        student = self.students["stu05"]
        res = center.post(f"/settlements/{month_key}/generate", {"studentIds": [student["student_id"]]})
        if res[0]["code"] != "OK":
            raise RuntimeError(f"生成 stu05 本月草稿失败: {res}")
        self.dec_bill_stu05 = res[0]["data"]["statementId"]

        def publish_open(key: str) -> dict:
            student = self.students[key]
            res = center.post(f"/settlements/{month_key}/generate", {"studentIds": [student["student_id"]]})
            item = next((x for x in res if x["key"] == str(student["student_id"])), None)
            if not item or item["code"] != "OK":
                raise RuntimeError(f"生成 {key} 本月月单失败: {res}")
            bill = center.get(f"/settlement-statements/{item['data']['statementId']}")
            pub = center.post(f"/settlements/{month_key}/publish", {
                "targets": [{"kind": "STATEMENT", "id": bill["statementId"]}],
                "appealPeriodDays": 7})
            pub_item = next((x for x in pub if x["key"] == bill["statementId"]), None)
            if not pub_item or pub_item["code"] != "OK":
                raise RuntimeError(f"公示 {key} 本月月单失败: {pub}")
            return center.get(f"/settlement-statements/{bill['statementId']}")

        # stu02：公示后发起两条申诉，一条待中心、一条待单位
        self.dec_bill_stu02 = publish_open("stu02")
        self._submit_appeal("stu02", self.dec_bill_stu02, unit_name="启航信息中心",
                            reason="当天实际工作 3 小时并延时整理机房，请核对公示分钟数。",
                            unit_review_op="经查当天签到签退记录完整，申请由中心复核。", decide=None)
        self._submit_appeal("stu02", self.dec_bill_stu02, unit_name="灵动体育馆",
                            reason="班次结束时间与公示不一致，申请核实。", unit_review_op=None, decide=None)

        # stu08：公示后维持原结算
        self.dec_bill_stu08 = publish_open("stu08")
        self._submit_appeal("stu08", self.dec_bill_stu08, unit_name="杏林食堂",
                            reason="对计薪分钟有疑问，申请核对。", unit_review_op="已核对打卡记录与班次一致。",
                            decide={"decision": "UPHOLD", "reason": "经复核原始打卡和排班记录，维持原结算。"})

        # stu04：公示后追加一个锁定班次，再通过申诉调整
        self.dec_bill_stu04 = publish_open("stu04")
        appeal = self._submit_appeal("stu04", self.dec_bill_stu04, unit_name="向阳行政服务中心",
                                     reason="少计了一次行政大厅引导班次，申请补计。",
                                     unit_review_op="经核实确有遗漏班次，同意补计。", decide=None)
        extra_dec = self.historical("office_guide", "stu04", in_month(MONTH, 16, 14), in_month(MONTH, 16, 17),
                                    "on_time", "LOCKED", None)
        self.students_extra_dec = extra_dec
        self.s.commit()
        decide = self.center.post(f"/appeals/{appeal['appealId']}/decision", {
            "decision": "ADJUST", "reason": "核实漏计一个班次，按批准时薪补计 180 分钟。",
            "workHourRevisionIds": [str(extra_dec["work"]["revision_id"])]})
        self.dec_bill_stu04 = center.get(f"/settlement-statements/{self.dec_bill_stu04['statementId']}")
        self.s.commit()
        print("  December bills: 2 draft, 3 published with appeals")

    def _submit_appeal(self, student_key: str, bill: dict, unit_name: str, reason: str,
                       unit_review_op: str | None, decide: dict | None) -> dict:
        student = self.students[student_key]
        client = Client(self.settings["origin"], student_key, PW)
        unit_key = next(k for k, v in self.employers.items() if v["name"] == unit_name)
        unit_id = str(self.employers[unit_key]["unit_id"])
        line = next((x for x in bill["lines"] if x["unitId"] == unit_id), None)
        if line is None:
            raise RuntimeError(f"{student_key} 的账单明细中找不到单位 {unit_name}: {bill['lines']}")
        appeal = student_ap = client.post("/appeals", {
            "publicationId": bill["publication"]["publicationId"], "lineId": line["lineId"], "reason": reason})
        if unit_review_op:
            employer = Client(self.settings["origin"], unit_key, PW)
            appeal = employer.post(f"/appeals/{appeal['appealId']}/unit-review", {"opinion": unit_review_op})
        if decide:
            self.center.post(f"/appeals/{appeal['appealId']}/decision", decide)
        return appeal

    # ------------------------------------------------------------------
    def seed_notices(self):
        def notice(recipient: int, event: str, notice_type: str, title: str, body: str,
                   target_type: str, target_id: int, read_at: dt.datetime | None = None):
            self.s.put("user_notice", recipient_user_id=recipient, event_key=f"demo:{event}",
                       notice_type_code=notice_type, title=title, body=body,
                       target_type_code=target_type, target_id=target_id, read_at=read_at)

        # 资格审核结果
        for key, st in self.students.items():
            if st["status"] == "APPROVED":
                notice(st["user_id"], f"qual-{key}", "QUALIFICATION_RESULT", "资格审核结果",
                       "在校资格审核已通过，可查看并报名岗位。", "STUDENT_VERIFICATION", st["verification_id"],
                       read_at=NOW - dt.timedelta(days=17) if key in ("stu01", "stu02", "stu03") else None)
            elif st["status"] == "RETURNED":
                notice(st["user_id"], f"qual-{key}", "QUALIFICATION_RESULT", "资格审核结果",
                       "资格申请已退回，请查看原因后补交。", "STUDENT_VERIFICATION", st["verification_id"])
        for key, em in self.employers.items():
            if em["status"] == "APPROVED":
                notice(em["user_id"], f"unit-{key}", "QUALIFICATION_RESULT", "入驻审核结果",
                       "用工单位入驻审核已通过，可发布岗位与班次。", "EMPLOYER_VERIFICATION", em["verification_id"],
                       read_at=NOW - dt.timedelta(days=26) if key == "emp01" else None)
            elif em["status"] == "RETURNED":
                notice(em["user_id"], f"unit-{key}", "QUALIFICATION_RESULT", "入驻审核结果",
                       "入驻申请已退回，请查看原因后重新上传经营证明。", "EMPLOYER_VERIFICATION", em["verification_id"])
        # 岗位审核
        notice(self.employers["emp02"]["user_id"], "post-canteen_returned", "POST_REVIEW_RESULT", "岗位审核结果",
               "岗位「面点档口助理」已退回，请查看原因后修改。", "POST", self.posts["canteen_returned"]["post_id"])
        # 待审报名的用工方通知
        rows = self.s.query("SELECT a.id, a.shift_id, s.post_id, p.unit_id, p.title FROM shift_application a "
                            "JOIN job_shift s ON s.id=a.shift_id JOIN job_post p ON p.id=s.post_id "
                            "WHERE a.status='PENDING'")
        for row in rows:
            employer = next((e for e in self.employers.values() if e["unit_id"] == row["unit_id"]), None)
            if employer:
                notice(employer["user_id"], f"application-{row['id']}", "APPLICATION", "新的岗位报名",
                       f"岗位「{row['title']}」收到新的报名，请及时审核。", "APPLICATION", row["id"])
        # 候补邀请
        if getattr(self, "invitation_pending_id", None):
            student = self.students["stu05"]
            notice(student["user_id"], f"invite-{self.invitation_pending_id}", "WAITLIST_INVITATION", "补位邀请",
                   "你有一条候补补位邀请，请在开班前确认是否接受。", "INVITATION", self.invitation_pending_id)
        # 请假
        notice(self.employers["emp01"]["user_id"], "leave-pending", "LEAVE_REVIEW", "待审核请假",
               "本单位有新的请假申请，请及时处理。", "LEAVE_REQUEST", self.leave_pending_id)
        notice(self.students["stu04"]["user_id"], f"leave-rejected-{self.leave_rejected_id}", "LEAVE_RESULT",
               "请假审核结果", "请假申请未通过，请查看原因。", "LEAVE_REQUEST", self.leave_rejected_id)
        notice(self.students["stu01"]["user_id"], f"leave-pending-{self.leave_pending2_id}", "LEAVE_REVIEW",
               "请假申请已提交", "请假申请已提交，等待用工方审核。", "LEAVE_REQUEST", self.leave_pending2_id,
               read_at=NOW - dt.timedelta(minutes=30))
        # 调班
        for row in self.s.query("SELECT id, source_assignment_id, status FROM shift_change_request")[:4]:
            notice(self.students["stu04"]["user_id"], f"change-{row['id']}", "SHIFT_CHANGE", "待确认调班",
                   "用工方提出调班，请查看目标班次并确认。", "SHIFT_CHANGE", row["id"])
        # 补报
        for row in self.s.query("SELECT r.id, c.assignment_id, a.student_id, st.user_id, a.shift_id, p.unit_id "
                                "FROM attendance_correction r JOIN attendance_case c ON c.id=r.attendance_id "
                                "JOIN shift_assignment a ON a.id=c.assignment_id JOIN student st ON st.id=a.student_id "
                                "JOIN job_shift s ON s.id=a.shift_id JOIN job_post p ON p.id=s.post_id "
                                "WHERE r.status='PENDING'"):
            employer = next((e for e in self.employers.values() if e["unit_id"] == row["unit_id"]), None)
            if employer:
                notice(employer["user_id"], f"makeup-{row['id']}", "MAKEUP_REVIEW", "考勤补报待核实",
                       "本单位收到考勤补报，请核实。", "ATTENDANCE", row["assignment_id"])
        # 工时待确认/审核（含 stu07 的超额裁定通知）
        for row in self.s.query("SELECT w.id, w.student_id, w.unit_id, st.user_id AS student_user, r.status "
                                "FROM work_hour w JOIN work_hour_revision r ON r.work_hour_id=w.id "
                                "AND r.revision_no=(SELECT MAX(x.revision_no) FROM work_hour_revision x WHERE x.work_hour_id=w.id) "
                                "JOIN student st ON st.id=w.student_id WHERE r.status IN ('PENDING_STUDENT','PENDING_UNIT')"):
            if row["status"] == "PENDING_STUDENT":
                notice(row["student_user"], f"work-confirm-{row['id']}", "WORK_HOURS_CONFIRM", "班内工时待确认",
                       "本班次已生成工时，可查看并确认。", "WORK_HOURS", row["id"])
            else:
                employer = next((e for e in self.employers.values() if e["unit_id"] == row["unit_id"]), None)
                if employer:
                    notice(employer["user_id"], f"work-audit-{row['id']}", "WORK_HOURS_AUDIT", "工时待审核",
                           "学生已确认工时，可在单位后台审核。", "WORK_HOURS", row["id"])
        if getattr(self, "overtime_records", None):
            first_work = self.s.scalar("SELECT w.id FROM work_hour w JOIN work_hour_revision r ON r.work_hour_id=w.id "
                                       "AND r.revision_no=(SELECT MAX(x.revision_no) FROM work_hour_revision x WHERE x.work_hour_id=w.id) "
                                       "WHERE w.student_id=%s AND w.work_month=%s AND r.status='OVERTIME_PENDING' LIMIT 1",
                                       (self.students["stu07"]["student_id"], MONTH))
            notice(self.employers["emp02"]["user_id"], f"overtime-{self.overtime_case_id}", "OVERTIME",
                   "待裁定计薪工时", "本单位有学生月工时超额，需要裁定计薪分钟。", "WORK_HOURS", first_work)
        self.s.commit()

    # ------------------------------------------------------------------
    def verify(self):
        print("\n数据量统计：")
        for table in ("sys_user", "student", "employer_unit", "job_post", "job_shift", "shift_application",
                      "shift_assignment", "attendance_case", "attendance_punch", "work_hour", "work_hour_revision",
                      "settlement_bill", "settlement_posting", "settlement_item", "settlement_appeal",
                      "user_notice", "operation_log"):
            print(f"  {table}: {self.s.scalar(f'SELECT COUNT(*) FROM `{table}`')}")
        origin = self.settings["origin"]
        print("\n账号登录与工作台自检：")
        checks = [("admin", "ADMIN", "/admin/ai/settings"), ("admin2", "ADMIN", "/admin/ai/settings"),
                  ("center", "CENTER", "/center/dashboard"), ("center2", "CENTER", "/center/dashboard"),
                  ("stu01", "STUDENT", "/me/dashboard"), ("stu05", "STUDENT", "/me/dashboard"),
                  ("stu08", "STUDENT", "/me/dashboard"), ("stu12", "STUDENT", "/me/dashboard"),
                  ("emp01", "EMPLOYER", "/employer/dashboard"), ("emp02", "EMPLOYER", "/employer/dashboard"),
                  ("emp06", "EMPLOYER", "/employer/dashboard")]
        for username, role, path in checks:
            client = Client(origin, username, PW)
            me = client.get("/auth/me")
            if role not in me["roles"]:
                raise RuntimeError(f"{username} 角色异常: {me['roles']}")
            client.get(path)
        print("  all demo accounts login OK")
        try:
            Client(origin).get("/posts")
            Client(origin, "center", PW).get("/admin/kb/documents?page=1&pageSize=10")
            Client(origin, "center", PW).get("/center/settlements?month=" + MONTH.strftime("%Y-%m"))
        except ApiError as err:
            print("  WARN verify:", err.code, str(err)[:200])
        try:
            center = Client(origin, "center", PW)
            summary = center.get(f"/center/dashboard")
            print("  center todos:", summary["todos"])
            emp = Client(origin, "emp01", PW)
            print("  emp01 todos:", emp.get("/employer/dashboard")["todos"])
            stu = Client(origin, "stu01", PW)
            print("  stu01 todos:", stu.get("/me/dashboard")["todos"])
        except ApiError as err:
            print("  WARN dashboard:", err)

    # ------------------------------------------------------------------
    def seed_policy_and_ai(self, admin: Client, center: Client, skip_ai: bool):
        try:
            docs = center.get("/admin/kb/documents?page=1&pageSize=20")
            matching = [x for x in docs["items"] if x["policyCode"] == "DEMO-WORK-STUDY"]
            existing = next((x for x in matching if x["status"] == "ACTIVE"), None)
            effective = (NOW - dt.timedelta(days=1)).date().isoformat()
            if existing is None and matching:
                draft = matching[-1]
                center.patch(f"/admin/kb/documents/{draft['documentId']}",
                             {"status": "ACTIVE", "effectiveDate": effective})
                existing = next(x for x in center.get("/admin/kb/documents?page=1&pageSize=50")["items"]
                                if x["policyCode"] == "DEMO-WORK-STUDY" and x["status"] == "ACTIVE")
                print("  policy published:", existing["documentId"])
            if existing is None:
                content = (ROOT / "开发文档" / "勤工助学演示制度.md").read_bytes()
                metadata = {"policyCode": "DEMO-WORK-STUDY", "title": "小蜂助学校园勤工助学办理规则（演示）",
                            "version": "1.1", "documentType": "MARKDOWN",
                            "effectiveDate": (NOW - dt.timedelta(days=1)).date().isoformat()}
                doc = center.multipart("/admin/kb/documents", {"metadata": metadata},
                                       {"file": ("勤工助学演示制度.md", content, "text/markdown")})
                doc_id = doc["documentId"]
                doc = center.patch(f"/admin/kb/documents/{doc_id}", {
                    "status": "ACTIVE", "effectiveDate": (NOW - dt.timedelta(days=1)).date().isoformat()})
                print("  policy published:", doc_id)
            else:
                doc_id = existing["documentId"]
            print("  policy document id:", doc_id)
            # 管理员设置为启用、优先本地通道（无远程密钥时小蜂可正常回答问题）
            settings = admin.get("/admin/ai/settings")
            channels = {c["channel"]: c for c in settings["channels"]}
            if not skip_ai and channels.get("LOCAL", {}).get("enabled"):
                admin.put("/admin/ai/settings", {"enabled": True, "preferredChannel": "LOCAL"})
                job = center.post("/admin/kb/index-rebuilds", {"channels": ["LOCAL"]})
                job_id = job["jobId"]
                for _ in range(180):
                    time.sleep(2)
                    state = center.get(f"/admin/kb/index-rebuilds/{job_id}")
                    if state["status"] in ("SUCCEEDED", "FAILED"):
                        break
                print("  local index rebuild:", state["status"])
                if state["status"] == "SUCCEEDED":
                    qa_student = Client(self.settings["origin"], "stu01", PW)
                    questions = [
                        "定位打卡失败怎么办？",
                        "漏打卡多久内可以补报？",
                        "工时确认和月度上限是怎么规定的？",
                        "结算公示期多久，对明细有异议怎么办？",
                    ]
                    for question in questions:
                        result = qa_student.chat(question)
                        print("  chat:", question, result.get("outcome"), len(result.get("text", "")),
                              "sources", len(result.get("sources", [])))
                        if result.get("answerId"):
                            try:
                                qa_student.post(f"/ai/answers/{result['answerId']}/feedback",
                                                {"rating": "HELPFUL", "comment": "演示反馈：回答清楚。"})
                            except ApiError:
                                pass
                    qa_employer = Client(self.settings["origin"], "emp01", PW)
                    result = qa_employer.chat("用工方在哪里审核考勤和工时？")
                    print("  chat(emp):", result.get("outcome"), len(result.get("text", "")))
            else:
                print("  local AI channel not enabled; skip index rebuild and chat")
        except Exception as error:  # 非致命：问答生成失败不影响业务演示数据
            print("  WARN policy/AI:", repr(error)[:500])


def backend_ready(origin: str) -> bool:
    try:
        with urllib.request.urlopen(origin + "/api/posts", timeout=5) as resp:
            return resp.status == 200
    except Exception:
        return False


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--skip-ai", action="store_true", help="不发布制度、不重建索引、不调用小蜂问答")
    args = parser.parse_args()
    settings = load_settings()
    print("origin:", settings["origin"], "env:", settings["env_path"])
    if not backend_ready(settings["origin"]):
        print(f"后端服务未启动：{settings['origin']} 无法访问。")
        print("请先双击根目录的“启动全部.bat”，等后端启动完成后再运行本脚本。")
        sys.exit(2)
    store = Store(settings["db"])
    store.reset()
    seed = Seed(store, settings)
    try:
        seed.seed_base()
        print("base / accounts / dicts ready")
        seed.seed_posts()
        seed.seed_future_shifts()
        seed.seed_november()
        print("november historical assignments ready")
        seed.seed_december()
        print("december historical assignments ready")
        seed.seed_overtime()
        print("overtime scenario ready")
        seed.seed_future_activity()
        print("future applications / leaves / changes ready")
        admin = Client(settings["origin"], settings["admin_username"], settings["admin_password"])
        center = Client(settings["origin"], settings["center_username"], settings["center_password"])
        seed.seed_settlements(admin, center)
        seed.seed_notices()
        print("notices ready")
        store.commit()
        seed.verify()
        if not args.skip_ai:
            seed.seed_policy_and_ai(admin, center, args.skip_ai)
    finally:
        store.close()
    print("\n演示数据生成完成。所有演示账号密码: 123456")
    print("  管理员 admin / admin2    资助中心 center / center2")
    print("  学生 stu01~stu12         用工方 emp01~emp08")


if __name__ == "__main__":
    main()
