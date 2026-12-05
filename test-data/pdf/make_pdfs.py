"""Builds three test PDFs (HTML printed by headless Chrome) plus the true rows of each as CSV.

1. bank-statement.pdf   - no grid lines (stream), header block, running balance, 3 pages
2. invoice-export.pdf   - ruled table (lattice), header repeated on every page
3. statement-wrapped.pdf - long descriptions that wrap onto two lines, page footers, a totals row
"""
import csv, html, random, subprocess, sys, datetime as dt
from pathlib import Path

HERE = Path(__file__).resolve().parent
CHROME = "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"
random.seed(7)

def write_csv(name, header, rows):
    with open(HERE / name, "w", newline="") as f:
        w = csv.writer(f); w.writerow(header); w.writerows(rows)

def to_pdf(name, body_html, css):
    src = HERE / (name + ".html")
    src.write_text(f"<!DOCTYPE html><html><head><meta charset='utf-8'><style>{css}</style></head><body>{body_html}</body></html>")
    subprocess.run([CHROME, "--headless=new", "--disable-gpu", "--no-pdf-header-footer",
                    f"--print-to-pdf={HERE / (name + '.pdf')}", src.as_uri()], check=True, capture_output=True)
    src.unlink()

def money(v): return f"{v:,.2f}"

# 1. Bank statement --------------------------------------------------------------------------
payees = ["Stripe payout", "AWS EMEA", "Office rent", "Payroll", "Google Workspace", "Client payment - Acme Corp",
          "Client payment - Globex", "Card fee", "Transfer to savings", "Uber Business", "Adobe Systems", "HMRC VAT"]
bal = 24_500.00; d = dt.date(2026, 9, 1); rows = []
for i in range(110):
    d += dt.timedelta(days=random.choice([0, 0, 1]))
    p = random.choice(payees)
    incoming = p.startswith("Client") or p.startswith("Stripe")
    amt = round(random.uniform(800, 9000) if incoming else random.uniform(5, 2500), 2)
    bal = round(bal + amt if incoming else bal - amt, 2)
    rows.append([d.strftime("%d %b %Y"), p, "" if incoming else money(amt), money(amt) if incoming else "", money(bal)])
write_csv("bank-statement.truth.csv", ["Date", "Description", "Paid out", "Paid in", "Balance"], rows)
trs = "".join("<tr>" + "".join(f"<td>{html.escape(c)}</td>" for c in r) + "</tr>" for r in rows)
to_pdf("bank-statement", f"""
<div class=bank>Northbank Business</div><p>Account: Meridian Studio Ltd &nbsp; Sort code 20-45-11 &nbsp; Account 4410 2291</p>
<p>Statement period 1 September 2026 to 30 September 2026</p>
<table><thead><tr><th>Date</th><th>Description</th><th class=n>Paid out</th><th class=n>Paid in</th><th class=n>Balance</th></tr></thead><tbody>{trs}</tbody></table>""",
"""body{font:11px Helvetica,Arial,sans-serif;margin:28px} .bank{font-size:20px;font-weight:bold} table{width:100%;border-collapse:collapse;margin-top:14px}
th{text-align:left;padding:4px 6px} td{padding:3px 6px} td:nth-child(n+3),th.n{text-align:right}""")

# 2. Invoice export, ruled -------------------------------------------------------------------
src = list(csv.DictReader(open(HERE.parent / "invoices-240.csv")))[:150]
hdr = ["Invoice Date", "Invoice #", "Customer", "Region", "Hours", "Amount (USD)", "Status"]
rows = [[r[h] for h in hdr] for r in src]
write_csv("invoice-export.truth.csv", hdr, rows)
trs = "".join("<tr>" + "".join(f"<td>{html.escape(c)}</td>" for c in r) + "</tr>" for r in rows)
to_pdf("invoice-export", f"<h2>Invoice register</h2><table><thead><tr>{''.join(f'<th>{h}</th>' for h in hdr)}</tr></thead><tbody>{trs}</tbody></table>",
"""body{font:10px Arial,sans-serif;margin:24px} table{width:100%;border-collapse:collapse} th,td{border:1px solid #444;padding:3px 5px}
th{background:#ddd} thead{display:table-header-group} td:nth-child(5),td:nth-child(6){text-align:right}""")

# 3. Wrapped descriptions, footers, totals ---------------------------------------------------
long = ["Consulting services for Q3 platform migration including data mapping workshop",
        "Monthly retainer", "Travel and accommodation for on-site training, Manchester",
        "Software licences (12 seats) annual renewal", "Design review"]
rows = []; total = 0
for i in range(60):
    amt = round(random.uniform(150, 6000), 2); total += amt
    rows.append([f"2026-10-{(i % 28) + 1:02d}", f"SUP-{3100 + i}", random.choice(long), money(amt)])
write_csv("statement-wrapped.truth.csv", ["Date", "Reference", "Description", "Amount"], rows)
pages = [rows[i:i + 22] for i in range(0, len(rows), 22)]
body = ""
for n, chunk in enumerate(pages, 1):
    trs = "".join("<tr>" + "".join(f"<td>{html.escape(c)}</td>" for c in r) + "</tr>" for r in chunk)
    tot = f"<tr class=tot><td></td><td></td><td>Total</td><td>{money(total)}</td></tr>" if n == len(pages) else ""
    body += (f"<section><h3>Supplier statement - Harbor Point Ltd</h3><table><thead><tr><th>Date</th><th>Reference</th><th>Description</th><th>Amount</th></tr></thead>"
             f"<tbody>{trs}{tot}</tbody></table><footer>Page {n} of {len(pages)} - Harbor Point Ltd, 14 Quay Street</footer></section>")
to_pdf("statement-wrapped", body, """body{font:11px Georgia,serif;margin:26px} section{page-break-after:always} table{width:100%;border-collapse:collapse}
th{text-align:left;border-bottom:1px solid #000;padding:4px} td{padding:4px;vertical-align:top} td:nth-child(3){width:45%} td:nth-child(4){text-align:right}
.tot td{border-top:2px solid #000;font-weight:bold} footer{margin-top:18px;color:#666;font-size:9px}""")
print("ok")
