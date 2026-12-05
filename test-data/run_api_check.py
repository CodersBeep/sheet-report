"""Upload each test file to a local SheetReport API, generate a report, print the figures.

Run: python3 test-data/run_api_check.py   (API on localhost:8080, dev profile)
Creates a local test account on first run and keeps it in test-data/test-account.local.
"""
import json, os, secrets, subprocess, sys, urllib.request, urllib.error

API = "http://localhost:8080/api"
HERE = os.path.dirname(os.path.abspath(__file__))
ACCOUNT = os.path.join(HERE, "test-account.local")


def call(method, path, body=None, token=None):
    req = urllib.request.Request(API + path, method=method,
                                 data=None if body is None else json.dumps(body).encode(),
                                 headers={"Content-Type": "application/json",
                                          **({"Authorization": f"Bearer {token}"} if token else {})})
    try:
        with urllib.request.urlopen(req) as r:
            raw = r.read().decode()
    except urllib.error.HTTPError as e:
        sys.exit(f"{method} {path} -> {e.code}: {e.read().decode()[:500]}")
    try:
        return json.loads(raw)
    except json.JSONDecodeError:
        return raw


def session():
    if os.path.exists(ACCOUNT):
        acc = json.load(open(ACCOUNT))
        return call("POST", "/auth/login", acc)
    acc = {"email": f"tester-{secrets.token_hex(4)}@example.test", "password": secrets.token_urlsafe(16)}
    s = call("POST", "/auth/register", {**acc, "name": "Test User"})
    json.dump(acc, open(ACCOUNT, "w"))
    return s


def upload(s, name):
    out = subprocess.run(["curl", "-s", "-H", f"Authorization: Bearer {s['token']}",
                          "-F", f"file=@{os.path.join(HERE, name)}",
                          f"{API}/workspaces/{s['workspaceId']}/datasets/upload"],
                         capture_output=True, text=True, check=True).stdout
    return json.loads(out)


def kpi(title, revenue, cost=None, points=()):
    return {"type": "kpi", "title": title, "dataPoints": list(points), "revenueColumn": revenue,
            "costColumn": cost, "compare": True}


def grouped(kind, title, by, measures, chart="bar", top=None):
    return {"type": kind, "title": title, "dataPoints": [], "groupBy": by, "measures": measures,
            "chartType": chart if kind == "chart" else None, "topN": top}


SUMMARY = {"type": "summary", "title": "Summary", "dataPoints": []}

CASES = [
    ("invoices-240.csv", {"title": "Invoices Jan-Aug 2026", "theme": "default", "currency": "USD",
                          "periodColumn": "Invoice Date", "granularity": "MONTH", "sections": [
        kpi("Key figures", "Amount (USD)", points=["Amount (USD)", "Hours"]),
        grouped("chart", "Amount by month", "Invoice Date", ["Amount (USD)"], "line"),
        grouped("chart", "Hours by month", "Invoice Date", ["Hours"], "line"),
        grouped("table", "Top customers", "Customer", ["Amount (USD)"], top=5),
        SUMMARY]}),
    ("branch-sales-dayfirst-inr.csv", {"title": "Branch sales", "theme": "default", "currency": "INR",
                                       "periodColumn": "Date", "granularity": "QUARTER", "sections": [
        kpi("Key figures", "Revenue", "Cost"),
        grouped("chart", "Revenue and cost by quarter", "Date", ["Revenue", "Cost"], "bar"),
        grouped("table", "By branch", "Branch", ["Revenue", "Cost"]),
        SUMMARY]}),
    ("orders-many-skus.xlsx", {"title": "Orders H1 2026", "theme": "default", "currency": "USD",
                               "periodColumn": "Order Date", "granularity": "MONTH", "sections": [
        kpi("Key figures", "Revenue", "Cost"),
        grouped("chart", "Revenue by SKU (no top N)", "SKU", ["Revenue"], "bar"),
        grouped("chart", "Revenue by category", "Category", ["Revenue"], "bar"),
        SUMMARY]}),
]

s = session()
print("signed in, email verified:", s.get("emailVerified"))
for name, spec in CASES:
    up = upload(s, name)
    if "error" in up:
        print(f"\n##### {name}: upload failed: {up['error']}")
        continue
    print(f"\n##### {name}: {up['totalRows']} rows, {up['totalColumns']} columns; upload warnings: {up.get('warnings')}")
    print("first row:", up["rows"][0])
    rid = call("POST", "/reports/generate", {"spec": spec, "rows": up["rows"]}, s["token"])
    r = call("GET", f"/reports/{rid}", token=s["token"])
    print(f"report {rid}: period {r.get('periodStart')} -> {r.get('periodEnd')}")
    for sec in r["sections"]:
        print(f"-- [{sec['type']}] {sec['title']}")
        for m in sec.get("metrics") or []:
            print(f"     {m.get('label') or m.get('name')}: {m.get('value')} {m.get('unit') or ''}"
                  f"  change={m.get('change')}{m.get('changeUnit') or ''} prev={m.get('previousValue')}")
        if sec.get("currentPeriodLabel"):
            print(f"     compared: {sec['currentPeriodLabel']} vs {sec['previousPeriodLabel']}")
        if sec.get("labels") is not None:
            labels = sec["labels"]
            print(f"     {len(labels)} groups: {labels[:10]}{' ...' if len(labels) > 10 else ''}")
            for se in sec.get("series") or []:
                v = se["values"]
                print(f"     {se['name']}: {v[:10]}{' ...' if len(v) > 10 else ''}")
        if sec.get("totals"):
            print(f"     totals: {sec['totals']}")
        if sec.get("text"):
            print("     text:", sec["text"].replace("\n", " | "))
        for w in sec.get("warnings") or []:
            print("     WARNING:", w)
