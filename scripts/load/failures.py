"""Breaks things on purpose and checks that no document is lost: with a web process and a document
process, as real Java processes (not a test context).

Usage (repo root, everything committed): python3 scripts/load/failures.py
Same throwaway containers and ports as run.py. About a minute and a half.
"""
import json
import pathlib
import signal
import subprocess
import tempfile
import threading
import time
import types
import urllib.request

import run


def call(path, token, data=None, content_type=None):
    headers = {"Authorization": f"Bearer {token}"} | ({"Content-Type": content_type} if content_type else {})
    with urllib.request.urlopen(urllib.request.Request(run.BASE + path, data, headers), timeout=10) as response:
        return response.status, json.load(response)


def upload(token, path):
    body = (b'--x\r\nContent-Disposition: form-data; name="file"; filename="' + path.name.encode()
            + b'"\r\n\r\n' + path.read_bytes() + b"\r\n--x--\r\n")
    start = time.time()
    status, document = call("/documents", token, body, "multipart/form-data; boundary=x")
    assert status == 202
    return document["id"], round((time.time() - start) * 1000)


def wait_for(document, token, status, limit=90):
    start = time.time()
    while time.time() - start < limit:
        if call(f"/documents/{document}", token)[1]["status"] == status:
            return round(time.time() - start, 1)
        time.sleep(0.1)
    raise SystemExit(f"{document} is not {status} after {limit} s")


def row(document):
    return run.sql(f"""SELECT status, attempt, (SELECT count(*) FROM chunks WHERE document_id = d.id),
        (SELECT count(*) FROM notifications WHERE document_id = d.id) FROM documents d WHERE id = '{document}'""")


def listen(token, events):
    request = urllib.request.Request(run.BASE + "/notifications/stream", headers={"Authorization": f"Bearer {token}"})
    try:
        for line in urllib.request.urlopen(request, timeout=300):
            if line.startswith(b"data:"):
                events.append(json.loads(line[5:]))
    except OSError:
        pass  # the app was stopped


def main():
    args = types.SimpleNamespace(heap="256m", fake_delay="2s")
    with tempfile.TemporaryDirectory(prefix="sa-load-", ignore_cleanup_errors=True) as folder:
        work, processes, events = pathlib.Path(folder), [], []
        commit = run.sh("git", "-C", str(run.REPO), "rev-parse", "--short", "HEAD")
        jar = run.build(work, commit)
        run.sh("python3", str(run.HERE / "make_pdfs.py"), str(work / "pdfs"), "--count", "3")
        pdfs = sorted((work / "pdfs").iterdir())
        log = open(work / "apps.log", "w")

        def start(port, consume):
            processes.append(run.start_app(jar, work, args, 1, log, port, consume))
            run.wait_for_health(processes[-1], f"http://localhost:{port}")
            return processes[-1]

        run.start_containers()
        try:
            start(28080, False)
            worker = start(28081, True)
            token = run.users(1)[0]
            threading.Thread(target=listen, args=(token, events), daemon=True).start()
            print("commit", commit)

            document, _ = upload(token, pdfs[0])
            print("normal: READY after", wait_for(document, token, "READY"), "s; status,attempt,chunks,notifications:",
                  row(document))

            document, _ = upload(token, pdfs[1])
            wait_for(document, token, "PROCESSING")
            time.sleep(3)  # in the middle: some chunks are stored
            worker.send_signal(signal.SIGKILL)
            worker.wait()
            print("worker killed (SIGKILL):", row(document), "| web process answers:", call("/documents", token)[0])
            start(28081, True)
            print("new worker up: READY after", wait_for(document, token, "READY"), "s more:", row(document))

            subprocess.run(["docker", "kill", run.RABBIT], check=True, capture_output=True)
            time.sleep(2)
            document, millis = upload(token, pdfs[2])
            print("RabbitMQ gone: upload still answers 202 in", millis, "ms:", row(document))
            run.start_rabbit()  # a new, empty one
            print("new RabbitMQ: READY after", wait_for(document, token, "READY"), "s:", row(document))

            time.sleep(1)
            print("pushed to the browser's stream by the web process:", [e["message"] for e in events])
        except BaseException:
            print((work / "apps.log").read_text()[-6000:])
            raise
        finally:
            for process in processes:
                process.terminate()
            for process in processes:
                process.wait(20)
            run.stop_containers()


if __name__ == "__main__":
    main()
