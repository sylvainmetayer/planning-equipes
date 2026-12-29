#!/usr/bin/env python3
"""Breaks the production stack on purpose, and says what got lost.

One invented festival (the showcase's, 72 people), the real containers, and
four failures: the mail server down during a publication, the application killed
in the middle of one, the database gone while a solve ends, the server killed
during a solve. Every check is played even after one failed: the exit status is
1 when something was lost, and the summary names it.

Run by .github/workflows/pannes.yml, against a throwaway stack ONLY: it stops
and kills the containers of the compose project it is given.
"""

import http.cookiejar
import json
import os
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from collections import Counter

APP = "http://127.0.0.1:8080"
MAILPIT = "http://127.0.0.1:8025"
SCENARIO = "src/main/resources/scenarios/vitrine-fete-du-jeu-de-pierrefeuille.yaml"
COMPOSE = os.environ["COMPOSE"].split()

lost: list[str] = []


def check(what: str, ok: bool, detail: object = "") -> None:
    print(f"{'  ok   ' if ok else '  PERDU'} {what}" + ("" if ok else f" — {detail}"), flush=True)
    if not ok:
        lost.append(f"{what} — {detail}")


def compose(*args: str) -> None:
    subprocess.run([*COMPOSE, *args], check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


class Client:
    """The organiser's browser: a session cookie and the edition of the tab."""

    def __init__(self) -> None:
        self.edition: str | None = None
        self.log_in()

    def log_in(self) -> None:
        class NoRedirect(urllib.request.HTTPRedirectHandler):
            def redirect_request(self, *_):
                return None

        jar = urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar())
        self.opener = urllib.request.build_opener(jar, NoRedirect)
        form = {"j_username": "admin", "j_password": os.environ["ADMIN_PASSWORD"]}
        try:
            self.opener.open(APP + "/j_security_check", urllib.parse.urlencode(form).encode(), timeout=30)
        except urllib.error.HTTPError as answer:
            if answer.code != 302:
                raise

    def call(self, method: str, path: str, body=None, kind="application/json", timeout=120):
        """(status, JSON or text); status 0 when the connection was cut."""
        data = body if isinstance(body, bytes) or body is None else json.dumps(body).encode()
        request = urllib.request.Request(APP + path, data, method=method)
        if data is not None:
            request.add_header("Content-Type", kind)
        if self.edition:
            request.add_header("X-Edition-Id", self.edition)
        try:
            with self.opener.open(request, timeout=timeout) as answer:
                status, raw = answer.status, answer.read().decode()
        except urllib.error.HTTPError as answer:
            status, raw = answer.code, answer.read().decode()
        except OSError as cut:
            return 0, str(cut)
        try:
            return status, json.loads(raw)
        except ValueError:
            return status, raw

    def ok(self, method: str, path: str, body=None, **options):
        status, answer = self.call(method, path, body, **options)
        if not 200 <= status < 300:
            sys.exit(f"{method} {path} : {status} {str(answer)[:400]}")
        return answer


def wait(what: str, condition, seconds: int = 180):
    end = time.monotonic() + seconds
    while time.monotonic() < end:
        try:
            value = condition()
        except (OSError, ValueError):
            value = None
        if value:
            return value
        time.sleep(1)
    sys.exit(f"{what} : toujours rien après {seconds} s")


def ready() -> bool:
    with urllib.request.urlopen(APP + "/q/health/ready", timeout=5) as answer:
        return answer.status == 200


def mails() -> Counter:
    """How many mails each address received."""
    with urllib.request.urlopen(MAILPIT + "/api/v1/messages?limit=2000", timeout=20) as answer:
        messages = json.load(answer)["messages"]
    return Counter(to["Address"] for message in messages for to in message["To"])


def seats(client: Client) -> list[str]:
    plan = client.ok("GET", "/api/planning/persisted")
    return sorted(f"{p['id']}={(p.get('animateur') or {}).get('id')}" for p in plan["postes"])


def job(client: Client, job_id: str) -> dict:
    return client.ok("GET", f"/api/jobs/{job_id}")


def solve(client: Client, seconds: int) -> str:
    return client.ok("POST", f"/api/solve/async/reference-data?seconds={seconds}", b"")["id"]


def finished(client: Client, job_id: str, seconds: int = 240) -> dict:
    def done():
        view = job(client, job_id)
        return view if view["status"] not in ("PENDING", "RUNNING", "QUEUED") else None

    return wait(f"calcul {job_id}", done, seconds)


def addressees(client: Client) -> set[str]:
    preview = client.ok("GET", "/api/planning/publication")
    return {person["email"] for person in preview["destinataires"] if person.get("email")}


def shuffle(client: Client) -> None:
    """A cold solve: another plan, hence something new to announce."""
    view = finished(client, client.ok("POST", "/api/solve/async/reference-data?seconds=15&reamorcage=AUCUN", b"")["id"])
    if view["status"] != "COMPLETED":
        sys.exit(f"calcul préparatoire : {view['status']} {view.get('error')}")


def killed_while_publishing(client: Client) -> None:
    print("\n1. Le serveur est tué au milieu d'une publication")
    expected = addressees(client)
    before = mails()
    sending = threading.Thread(target=client.call, args=("POST", "/api/planning/publication", {}), daemon=True)
    sending.start()
    wait("premiers mails", lambda: sum((mails() - before).values()) >= 10, 60)
    compose("kill", "-s", "SIGKILL", "app")
    sending.join(30)
    first = mails() - before
    check("la coupure est bien tombée au milieu", 0 < len(first) < len(expected), f"{len(first)}/{len(expected)}")
    compose("up", "-d", "app")
    wait("application", ready)
    client.log_in()
    left = addressees(client)
    check("personne de déjà prévenu n'est repris, à un mail près", len(left & set(first)) <= 1, len(left & set(first)))
    check("ceux qui n'ont rien reçu sont tous repris", expected - set(first) <= left, len(expected - set(first) - left))
    client.ok("POST", "/api/planning/publication", {}, timeout=300)
    total = mails() - before
    check("chacun a reçu son planning", set(total) >= expected, f"{len(expected - set(total))} sans rien")
    twice = [address for address, count in total.items() if count > 1]
    check("au plus une personne l'a reçu deux fois", len(twice) <= 1, len(twice))


def mail_server_down(client: Client) -> None:
    print("\n2. Le serveur de mails est arrêté pendant une publication")
    shuffle(client)
    expected = addressees(client)
    before = mails()
    compose("stop", "mailpit")
    status, report = client.call("POST", "/api/planning/publication", {}, timeout=900)
    check("la publication répond et compte les échecs", status == 200 and len(report["echecs"]) == len(expected),
          f"{status} {str(report)[:200]}")
    compose("start", "mailpit")
    wait("serveur de mails", lambda: mails() is not None)
    # Mailpit keeps its messages in memory here: what counts is what arrives from now on.
    before = mails()
    # The next publication does not count them (ADR 0011): « Renvoyer les envois en échec » does.
    state = client.ok("GET", "/api/planning/publication/etat")
    failed = [p["animateurId"] for p in state["personnes"] if (p["envoi"] or {}).get("statut") == "ECHEC"]
    check("chaque personne manquée est dite en échec", len(failed) == len(expected), f"{len(failed)}/{len(expected)}")
    for person in failed:
        # A server just back may take a few seconds to be found again: one presses the button once more.
        wait("renvoi", lambda: client.call("POST", f"/api/planning/envoi/animateur/{person}", b"")[0] == 200, 90)
    total = mails() - before
    check("une fois le mail revenu, le renvoi atteint chacun", set(total) >= expected,
          f"{len(expected - set(total))} personnes sur {len(expected)} sans leur planning")


def database_gone(client: Client) -> None:
    print("\n3. La base s'arrête pendant un calcul")
    short = solve(client, 40)
    time.sleep(10)
    compose("stop", "postgres")
    status, answer = client.call("GET", "/api/animateurs", timeout=60)
    check("une page demandée pendant la panne reçoit un refus propre", status in (500, 503) and "Exception" not in str(answer),
          f"{status} {str(answer)[:200]}")
    time.sleep(8)
    compose("start", "postgres")
    wait("application", ready)
    view = finished(client, short)
    check("une coupure au milieu du calcul ne le perd pas", view["status"] == "COMPLETED", f"{view['status']} {view.get('error')}")

    before = seats(client)
    late = solve(client, 25)
    time.sleep(12)
    compose("stop", "postgres")
    time.sleep(35)  # the solve ends in the dark
    compose("start", "postgres")
    wait("application", ready)
    view = finished(client, late)
    check("un calcul fini pendant la panne n'est pas perdu", view["status"] == "COMPLETED", f"{view['status']} {view.get('error')}")
    if view["status"] != "COMPLETED":
        check("le planning d'avant est intact", seats(client) == before, "il a changé")
    again = finished(client, solve(client, 10))
    check("le calcul suivant part normalement", again["status"] == "COMPLETED", f"{again['status']} {again.get('error')}")


def killed_while_solving(client: Client) -> None:
    print("\n4. Le serveur est tué pendant un calcul")
    before = seats(client)
    cut = solve(client, 60)
    time.sleep(15)
    compose("kill", "-s", "SIGKILL", "app")
    compose("up", "-d", "app")
    wait("application", ready)
    client.log_in()
    view = job(client, cut)
    check("le calcul est dit interrompu, avec une phrase", view["status"] == "INTERROMPU" and bool(view.get("error")),
          f"{view['status']} {view.get('error')}")
    check("le planning d'avant est intact", seats(client) == before, "il a changé")
    again = finished(client, solve(client, 10))
    check("le calcul suivant part normalement", again["status"] == "COMPLETED", f"{again['status']} {again.get('error')}")


def main() -> None:
    client = Client()
    client.edition = next(edition["id"] for edition in client.ok("GET", "/api/editions") if edition["active"])
    with open(SCENARIO, "rb") as scenario:
        imported = client.ok("POST", "/api/reference-data/import-scenario-fichier", scenario.read(), kind="application/x-yaml")
    client.edition = imported["editionId"]
    client.ok("PUT", f"/api/editions/{client.edition}/active", b"")
    shuffle(client)
    for failure in (killed_while_publishing, mail_server_down, database_gone, killed_while_solving):
        failure(client)
    print(f"\n{len(lost)} perte(s)")
    for line in lost:
        print(f"::error::{line}")
    sys.exit(bool(lost))


if __name__ == "__main__":
    main()
