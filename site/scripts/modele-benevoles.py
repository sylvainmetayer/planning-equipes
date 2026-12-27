#!/usr/bin/env python3
"""Writes the volunteer rota template offered on /modele-planning-benevoles/.

From site/, with LibreOffice installed (it prints the PDF):
    uv run --no-project --with openpyxl python scripts/modele-benevoles.py

All data is invented (the fictional Fête du jeu de Pierrefeuille).
"""
import subprocess
import tempfile
from datetime import time
from pathlib import Path

from openpyxl import Workbook
from openpyxl.styles import Alignment, Border, Font, PatternFill, Side
from openpyxl.worksheet.datavalidation import DataValidation

OUT = Path(__file__).resolve().parent.parent / "src" / "exemples"
# shortcut: fixed room for 200 seats and 60 people, stated on the page; raise if asked
SEATS, PEOPLE = 200, 60

LANGS = {
    "fr": {
        "file": "modele-planning-benevoles",
        "sheets": ("Créneaux", "Personnes", "Heures"),
        "slots": ["Jour", "Poste", "Début", "Fin", "Heures", "Personne"],
        "people": ["Personne", "Samedi", "Dimanche", "Remarque"],
        "hours": ["Personne", "Créneaux", "Total d'heures"],
        "days": ("Samedi", "Dimanche"),
        "posts": ("Accueil", "Ludothèque", "Coin des petits"),
        "names": [("Camille", "9 h - 18 h", "non", ""), ("Jade", "14 h - 18 h", "14 h - 18 h", ""),
                  ("Tom", "9 h - 13 h", "9 h - 18 h", "préfère l'accueil"), ("Hugo", "non", "14 h - 18 h", "")],
        "note": "Ce tableau ne vérifie pas le Code du travail ni aucune règle de durée, de repos ou d'âge.",
        "title": "Planning des bénévoles : ____________________",
    },
    "en": {
        "file": "volunteer-rota-template",
        "sheets": ("Shifts", "People", "Hours"),
        "slots": ["Day", "Post", "Start", "End", "Hours", "Person"],
        "people": ["Person", "Saturday", "Sunday", "Note"],
        "hours": ["Person", "Shifts", "Total hours"],
        "days": ("Saturday", "Sunday"),
        "posts": ("Welcome desk", "Games library", "Toddlers' corner"),
        "names": [("Camille", "9:00-18:00", "no", ""), ("Jade", "14:00-18:00", "14:00-18:00", ""),
                  ("Tom", "9:00-13:00", "9:00-18:00", "prefers the welcome desk"), ("Hugo", "no", "14:00-18:00", "")],
        "note": "This spreadsheet checks no labour law and no rule on working hours, rest or age.",
        "title": "Volunteer rota: ____________________",
    },
}

# (day, post, start, end, person): one row per seat, an empty person is a seat to fill
EXAMPLE = [
    (0, 0, 9, 13, "Camille"), (0, 0, 14, 18, "Jade"), (0, 1, 9, 13, "Tom"), (0, 1, 14, 18, "Camille"),
    (0, 2, 14, 18, ""), (1, 0, 9, 13, "Tom"), (1, 1, 14, 18, "Jade"), (1, 2, 14, 18, "Hugo"),
]

HEAD_FILL = PatternFill("solid", fgColor="DDE8E1")
LINE = Side(style="thin", color="888888")


def head(ws, columns, widths, row=1):
    for i, (label, width) in enumerate(zip(columns, widths), 1):
        cell = ws.cell(row, i, label)
        cell.font, cell.fill = Font(bold=True), HEAD_FILL
        ws.column_dimensions[cell.column_letter].width = width


def printable(ws):
    ws.page_setup.paperSize = ws.PAPERSIZE_A4
    ws.page_setup.orientation = "landscape"
    ws.sheet_properties.pageSetUpPr.fitToPage = True
    ws.page_setup.fitToHeight = 0


def workbook(t):
    wb = Workbook()
    slots, people, hours = wb.active, wb.create_sheet(t["sheets"][1]), wb.create_sheet(t["sheets"][2])
    slots.title = t["sheets"][0]
    head(slots, t["slots"], [12, 22, 8, 8, 8, 20])
    head(people, t["people"], [20, 16, 16, 30])
    head(hours, t["hours"], [20, 12, 16])
    for ws in (slots, people, hours):
        ws.freeze_panes = "A2"
        ws.print_title_rows = "1:1"
        printable(ws)

    for r in range(2, SEATS + 2):
        if r - 2 < len(EXAMPLE):
            day, post, start, end, who = EXAMPLE[r - 2]
            for col, value in enumerate((t["days"][day], t["posts"][post], time(start), time(end)), 1):
                slots.cell(r, col, value)
            slots.cell(r, 6, who or None)
        slots.cell(r, 3).number_format = slots.cell(r, 4).number_format = "hh:mm"
        # MOD: a shift that ends after midnight still counts positive
        slots.cell(r, 5, f'=IF(OR(C{r}="",D{r}=""),"",MOD(D{r}-C{r},1)*24)')

    for r, row in enumerate(t["names"], 2):
        for col, value in enumerate(row, 1):
            people.cell(r, col, value or None)

    # A misspelt name would silently drop hours: pick it from the People sheet
    pick = DataValidation(type="list", formula1=f"'{people.title}'!$A$2:$A${PEOPLE + 1}", allow_blank=True)
    pick.showErrorMessage = True
    pick.add(f"F2:F{SEATS + 1}")
    slots.add_data_validation(pick)

    s, p, last = f"'{slots.title}'", f"'{people.title}'", SEATS + 1
    for r in range(2, PEOPLE + 2):
        hours.cell(r, 1, f'=IF({p}!A{r}="","",{p}!A{r})')
        hours.cell(r, 2, f'=IF(A{r}="","",COUNTIF({s}!$F$2:$F${last},A{r}))')
        hours.cell(r, 3, f'=IF(A{r}="","",SUMIF({s}!$F$2:$F${last},A{r},{s}!$E$2:$E${last}))')
    hours["E1"] = t["note"]
    hours["E1"].alignment = Alignment(wrap_text=True, vertical="top")
    hours.column_dimensions["E"].width = 50
    return wb


def blank_sheet(t):
    """One A4 page to fill by hand: the columns of the shifts sheet, empty lines."""
    wb = Workbook()
    ws = wb.active
    ws.title = t["sheets"][0]
    ws["A1"] = t["title"]
    ws["A1"].font = Font(bold=True, size=14)
    columns = [c for i, c in enumerate(t["slots"]) if i != 4]  # no computed column on paper
    head(ws, columns, [16, 30, 12, 12, 40], row=3)
    for row in ws.iter_rows(min_row=3, max_row=22, max_col=len(columns)):
        ws.row_dimensions[row[0].row].height = 21
        for cell in row:
            cell.border = Border(top=LINE, bottom=LINE, left=LINE, right=LINE)
    ws["A24"] = t["note"]
    printable(ws)
    ws.page_setup.fitToHeight = 1  # exactly one page
    return wb


for t in LANGS.values():
    workbook(t).save(OUT / f"{t['file']}.xlsx")
    with tempfile.TemporaryDirectory() as tmp:
        source = Path(tmp) / f"{t['file']}.xlsx"
        blank_sheet(t).save(source)
        subprocess.run(["soffice", "--headless", "--convert-to", "pdf", "--outdir", str(OUT), str(source)], check=True)
