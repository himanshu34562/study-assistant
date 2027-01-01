#!/usr/bin/env python3
"""Measures how well search finds the right page, and how well the chat cites it.

Needs the app running with real Gemini (see docs/phases/phase-3-rag-chat.md). Uses only Python's
standard library. Creates a new user, uploads the synthetic notes, asks every question, and writes
results/rag-eval-<time>.json. Usage:  scripts/eval/run.py [--url http://localhost:8080] [--no-chat]
"""
import argparse, json, pathlib, platform, subprocess, sys, time, urllib.error, urllib.parse, urllib.request, uuid

HERE = pathlib.Path(__file__).parent
ROOT = HERE.parent.parent
K = 6  # as many passages as the chat gets (ChatService.PASSAGES)


def pdf(pages):
    """A plain text PDF, one page per entry. Enough for Tika, and no library needed."""
    objects = ["<< /Type /Catalog /Pages 2 0 R >>",
               f"<< /Type /Pages /Count {len(pages)} /Kids [{' '.join(f'{4 + 2 * i} 0 R' for i in range(len(pages)))}] >>",
               "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>"]
    for i, page in enumerate(pages):
        lines = []
        for paragraph in page.split("\n"):
            line = ""
            for word in paragraph.split():
                if len(line) + len(word) > 90:
                    lines.append(line)
                    line = ""
                line = f"{line} {word}".strip()
            lines.append(line)
        shown = " ".join("(" + l.replace("\\", r"\\").replace("(", r"\(").replace(")", r"\)") + ") Tj T*" for l in lines)
        content = f"BT /F1 11 Tf 15 TL 40 760 Td {shown} ET"
        objects.append(f"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents {5 + 2 * i} 0 R "
                       "/Resources << /Font << /F1 3 0 R >> >> >>")
        objects.append(f"<< /Length {len(content)} >>\nstream\n{content}\nendstream")
    out, offsets = "%PDF-1.4\n", []
    for number, obj in enumerate(objects, 1):
        offsets.append(len(out))
        out += f"{number} 0 obj\n{obj}\nendobj\n"
    xref = len(out)
    out += f"xref\n0 {len(objects) + 1}\n0000000000 65535 f \n" + "".join(f"{o:010d} 00000 n \n" for o in offsets)
    return (out + f"trailer << /Size {len(objects) + 1} /Root 1 0 R >>\nstartxref\n{xref}\n%%EOF\n").encode("ascii")


class Api:
    def __init__(self, url):
        self.url, self.token = url, None

    def call(self, path, body=None, content_type="application/json"):
        """GET without a body, else POST. Waits and repeats when the app says 429 or 503."""
        data = body if body is None or isinstance(body, bytes) else json.dumps(body).encode()
        for attempt in range(8):
            request = urllib.request.Request(self.url + path, data)
            if data is not None:
                request.add_header("Content-Type", content_type)
            if self.token:
                request.add_header("Authorization", "Bearer " + self.token)
            try:
                with urllib.request.urlopen(request, timeout=150) as response:
                    return json.load(response)
            except urllib.error.HTTPError as e:
                if e.code not in (429, 503) or attempt == 7:
                    sys.exit(f"{path}: HTTP {e.code} {e.read().decode()[:300]}")
                time.sleep(float(e.headers.get("Retry-After") or 10))


def main():
    args = argparse.ArgumentParser()
    args.add_argument("--url", default="http://localhost:8080")
    args.add_argument("--no-chat", action="store_true", help="only measure the search")
    args.add_argument("--pdf", type=pathlib.Path, help="your own PDF instead of the synthetic notes")
    args.add_argument("--questions", type=pathlib.Path, default=HERE / "questions.json")
    args = args.parse_args()
    if args.pdf:
        filename, content, about = args.pdf.name, args.pdf.read_bytes(), f"{args.pdf.name} (real class notes, not in the repo)"
    else:
        corpus = json.loads((HERE / "corpus.json").read_text())
        filename, content, about = corpus["filename"], pdf(corpus["pages"]), f"{len(corpus['pages'])} synthetic pages"
    questions = json.loads(args.questions.read_text())
    api = Api(args.url)

    user = {"email": f"eval-{uuid.uuid4()}@example.com", "password": uuid.uuid4().hex}
    api.call("/auth/signup", user)
    api.token = api.call("/auth/login", user)["accessToken"]
    boundary = uuid.uuid4().hex
    form = (f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="{filename}"\r\n'
            "Content-Type: application/pdf\r\n\r\n").encode() + content + f"\r\n--{boundary}--\r\n".encode()
    document = api.call("/documents", form, f"multipart/form-data; boundary={boundary}")["id"]
    while (status := api.call(f"/documents/{document}"))["status"] not in ("READY", "FAILED"):
        time.sleep(1)
    if status["status"] == "FAILED":
        sys.exit(f"The notes could not be processed: {status['failureReason']}")

    rows = []
    for item in questions:
        row = {"question": item["q"], "expected": item["pages"]}
        if item.get("figure"):  # the answer is only inside a picture, which we don't read
            row["figure"] = True
        hits = api.call(f"/search?k={K}&q=" + urllib.parse.quote(item["q"]))
        row["found"] = [h["page"] for h in hits]
        row["scores"] = [round(h["score"], 3) for h in hits]
        if not args.no_chat:
            reply = api.call("/chat", {"question": item["q"]})
            row["answer"] = reply["answer"]
            row["cited"] = [c["page"] for c in reply["citations"]]
        rows.append(row)
        print(".", end="", flush=True)
    print()

    answerable = [r for r in rows if r["expected"] and not r.get("figure")]
    figures = [r for r in rows if r.get("figure")]
    rank = lambda r: next((i for i, p in enumerate(r["found"], 1) if p in r["expected"]), None)
    share = lambda good, all_: f"{sum(map(bool, good))}/{len(all_)}"
    summary = {f"hit@{k}": share([(rank(r) or 99) <= k for r in answerable], answerable) for k in (1, 3, K)}
    summary["mrr"] = round(sum(1 / rank(r) if rank(r) else 0 for r in answerable) / len(answerable), 3)
    if not args.no_chat:
        unanswerable = [r for r in rows if not r["expected"]]
        summary["cites an expected page"] = share([set(r["cited"]) & set(r["expected"]) for r in answerable], answerable)
        summary["cites only expected pages"] = share(
            [r["cited"] and set(r["cited"]) <= set(r["expected"]) for r in answerable], answerable)
        summary["says it is not in the documents"] = share([not r["cited"] for r in unanswerable], unanswerable)

    if figures and not args.no_chat:
        summary["answer only in a picture: cites the page"] = share([set(r["cited"]) & set(r["expected"]) for r in figures], figures)
    if args.pdf and not args.no_chat:  # answers quote the notes, and results/ is public
        private = ROOT / "results" / "private"
        private.mkdir(parents=True, exist_ok=True)
        (private / time.strftime("answers-%Y%m%d-%H%M%S.json")).write_text(
            json.dumps([{k: r[k] for k in ("question", "answer", "cited")} for r in rows], indent=1, ensure_ascii=False))
        for r in rows:
            del r["answer"]

    git = lambda *a: subprocess.run(["git", "-C", str(ROOT), *a], capture_output=True, text=True).stdout.strip()
    result = {"date": time.strftime("%Y-%m-%d %H:%M:%S %z"), "commit": git("rev-parse", "--short", "HEAD"),
              "uncommitted_changes": bool(git("status", "--porcelain")), "machine": platform.platform(),
              "corpus": about, "summary": summary, "questions": rows}
    (ROOT / "results").mkdir(exist_ok=True)
    path = ROOT / "results" / time.strftime("rag-eval-%Y%m%d-%H%M%S.json")
    path.write_text(json.dumps(result, indent=1, ensure_ascii=False) + "\n")
    print(json.dumps(summary, indent=1))
    for r in rows:
        if r["expected"] and (rank(r) != 1 or not args.no_chat and not set(r["cited"]) & set(r["expected"])) \
                or not r["expected"] and r.get("cited"):
            print("look at:", r["question"], "expected", r["expected"], "found", r["found"], "cited", r.get("cited"))
    print("written to", path.relative_to(ROOT))


if __name__ == "__main__":
    main()
