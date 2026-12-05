"""
Demo file for sales calls: a bookkeeper's monthly export covering 8 small-business clients (all fictional).

One row per client, month and service line, with revenue and expenses, the shape of a QuickBooks
"Profit and Loss by Class" export flattened to a table. Jan–Nov 2026, with each business's own seasonality.

    python make_demo_file.py [out.xlsx]      (needs openpyxl)
"""
import datetime as dt
import random
import sys

from openpyxl import Workbook
from openpyxl.styles import Font

random.seed(2026)

# client: (service line: monthly revenue base), expense ratio, seasonality by month 1..12
CLIENTS = {
    "Harbor View Rentals": ({"Nightly rentals": 14200, "Cleaning fees": 2100}, 0.46,
                            [0.55, 0.6, 0.8, 0.9, 1.1, 1.45, 1.6, 1.55, 1.1, 0.85, 0.65, 0.8]),
    "Keystone Home Inspections": ({"Home inspections": 11800, "Radon testing": 1900, "Re-inspections": 900}, 0.38,
                                  [0.7, 0.8, 1.0, 1.2, 1.3, 1.3, 1.2, 1.15, 1.0, 0.9, 0.75, 0.6]),
    "Happy Tails Pet Care": ({"Dog walking": 7400, "Boarding": 5200, "Grooming": 3100}, 0.52,
                             [0.85, 0.85, 0.95, 1.0, 1.05, 1.2, 1.3, 1.25, 1.0, 0.95, 1.15, 1.35]),
    "Summit Ridge Builders": ({"Contracts": 48000, "Change orders": 6500}, 0.71,
                              [0.6, 0.65, 0.9, 1.1, 1.25, 1.3, 1.3, 1.25, 1.15, 1.0, 0.8, 0.6]),
    "Bloom Floral Studio": ({"Weddings & events": 9800, "Retail": 4300}, 0.58,
                            [0.5, 1.4, 0.8, 1.0, 1.6, 1.7, 1.3, 1.1, 1.2, 1.1, 0.9, 1.4]),
    "Maple Street Bakery": ({"Retail": 16500, "Wholesale": 7200, "Catering": 3800}, 0.64,
                            [0.85, 0.9, 0.95, 1.0, 1.0, 0.95, 0.9, 0.9, 1.0, 1.05, 1.35, 1.5]),
    "Northpoint Fitness": ({"Memberships": 21000, "Personal training": 6400}, 0.55,
                           [1.35, 1.2, 1.05, 1.0, 0.95, 0.9, 0.85, 0.9, 1.05, 1.0, 0.95, 0.85]),
    "Cedar Lane Dental": ({"Hygiene": 18500, "Treatments": 24500}, 0.62,
                          [0.95, 0.95, 1.0, 1.0, 1.0, 0.95, 0.9, 0.95, 1.05, 1.05, 1.1, 1.2]),
}
MONTHS = list(range(1, 12))  # Jan–Nov 2026: November closed, December not yet


def main(out: str) -> None:
    wb = Workbook()
    ws = wb.active
    ws.title = "P&L by client"
    ws.append(["Client", "Month", "Service Line", "Revenue", "Expenses"])
    for c in ws[1]:
        c.font = Font(bold=True)
    growth_by_client = {name: random.uniform(-0.004, 0.018) for name in CLIENTS}
    for month in MONTHS:
        for client, (lines, ratio, season) in CLIENTS.items():
            trend = 1 + growth_by_client[client] * (month - 1)
            for line, base in lines.items():
                revenue = base * season[month - 1] * trend * random.uniform(0.9, 1.1)
                expenses = revenue * ratio * random.uniform(0.88, 1.12)
                ws.append([client, dt.date(2026, month, 1), line, round(revenue, 2), round(expenses, 2)])
    for row in ws.iter_rows(min_row=2):
        row[1].number_format = "mmm yyyy"
        row[3].number_format = row[4].number_format = "#,##0.00"
    for col, width in zip("ABCDE", (28, 12, 20, 14, 14)):
        ws.column_dimensions[col].width = width
    wb.save(out)
    print(f"wrote {out}: {ws.max_row - 1} rows, {len(CLIENTS)} clients")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "client-pnl-2026.xlsx")
