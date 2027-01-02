"""Writes text-only PDFs with different content, so no chunk is answered from the embedding cache.

Usage: python3 scripts/load/make_pdfs.py <folder> [--count 40] [--pages 20]
Standard library only. Random but repeatable: the same arguments give the same files.
"""
import argparse
import pathlib
import random
import zlib

SYLLABLES = ("ka lo mi ter ran po se vi du en ar tis gel no ba cru fi ost hy per ma li con tra ne "
             "qu el si mo der").split()


def words(rng, count):
    return ["".join(rng.choices(SYLLABLES, k=rng.randint(1, 4))) for _ in range(count)]


def page_stream(rng, lines=32, words_per_line=11):
    text = "\n".join(f"({' '.join(words(rng, words_per_line))}.) Tj T*" for _ in range(lines))
    return zlib.compress(f"BT /F1 10 Tf 14 TL 50 790 Td\n{text}\nET".encode())


def pdf(rng, pages):
    # Objects: 1 catalog, 2 page tree, 3 font, then a page and its content for every page.
    kids = " ".join(f"{4 + 2 * i} 0 R" for i in range(pages))
    objects = [b"<< /Type /Catalog /Pages 2 0 R >>",
               f"<< /Type /Pages /Kids [{kids}] /Count {pages} >>".encode(),
               b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>"]
    for i in range(pages):
        objects.append(f"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents {5 + 2 * i} 0 R "
                       f"/Resources << /Font << /F1 3 0 R >> >> >>".encode())
        data = page_stream(rng)
        objects.append(b"<< /Length %d /Filter /FlateDecode >>\nstream\n%s\nendstream" % (len(data), data))
    out = bytearray(b"%PDF-1.4\n")
    offsets = []
    for number, body in enumerate(objects, 1):
        offsets.append(len(out))
        out += b"%d 0 obj\n%s\nendobj\n" % (number, body)
    xref = len(out)
    out += b"xref\n0 %d\n0000000000 65535 f \n" % (len(objects) + 1)
    out += b"".join(b"%010d 00000 n \n" % offset for offset in offsets)
    out += b"trailer << /Size %d /Root 1 0 R >>\nstartxref\n%d\n%%%%EOF\n" % (len(objects) + 1, xref)
    return bytes(out)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("folder", type=pathlib.Path)
    parser.add_argument("--count", type=int, default=40)
    parser.add_argument("--pages", type=int, default=20)
    args = parser.parse_args()
    args.folder.mkdir(parents=True, exist_ok=True)
    for i in range(args.count):
        (args.folder / f"doc-{i:03}.pdf").write_bytes(pdf(random.Random(i), args.pages))


if __name__ == "__main__":
    main()
