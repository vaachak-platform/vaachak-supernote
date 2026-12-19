#!/usr/bin/env python3
"""Bounded real PDFium host render smoke. Not a Rust cache or device benchmark."""
import ctypes as C
import hashlib
import importlib.util
import json
from pathlib import Path
import resource
import sys
import time

P = C.c_void_p
I = C.c_int
D = C.c_double
MAX_BYTES = 64 * 1024 * 1024
WIDTH, HEIGHT = 600, 800


def require(ok, message):
    if not ok:
        raise ValueError(message)


def bind(lib, name, result, *args):
    fn = getattr(lib, name)
    fn.restype = result
    fn.argtypes = list(args)
    return fn


def digest(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def render_corpus(library, archive, documents):
    # Compare actual loaded library bytes to verified upstream archive before calling C.
    path = Path(__file__).resolve().parents[2] / 'tools/study-reader-pdfium.py'
    spec = importlib.util.spec_from_file_location('pdfium_pin', path)
    pin = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(pin)
    _, expected, machine = pin.ASSETS['host']
    binary, _ = pin.read_archive(archive, expected, machine)
    require(digest(library) == hashlib.sha256(binary).hexdigest(), 'Loaded library differs from pinned release')
    require(0 < len(documents) <= 16, 'Corpus size out of bounds')
    lib = C.CDLL(str(library.resolve()))
    init = bind(lib, 'FPDF_InitLibrary', None)
    destroy = bind(lib, 'FPDF_DestroyLibrary', None)
    load = bind(lib, 'FPDF_LoadDocument', P, C.c_char_p, C.c_char_p)
    close = bind(lib, 'FPDF_CloseDocument', None, P)
    count = bind(lib, 'FPDF_GetPageCount', I, P)
    load_page = bind(lib, 'FPDF_LoadPage', P, P, I)
    close_page = bind(lib, 'FPDF_ClosePage', None, P)
    pw = bind(lib, 'FPDF_GetPageWidth', D, P)
    ph = bind(lib, 'FPDF_GetPageHeight', D, P)
    bitmap = bind(lib, 'FPDFBitmap_Create', P, I, I, I)
    fill = bind(lib, 'FPDFBitmap_FillRect', I, P, I, I, I, I, C.c_ulong)
    draw = bind(lib, 'FPDF_RenderPageBitmap', None, P, P, I, I, I, I, I, I)
    buffer = bind(lib, 'FPDFBitmap_GetBuffer', P, P)
    stride = bind(lib, 'FPDFBitmap_GetStride', I, P)
    free = bind(lib, 'FPDFBitmap_Destroy', None, P)
    text_load = bind(lib, 'FPDFText_LoadPage', P, P)
    text_count = bind(lib, 'FPDFText_CountChars', I, P)
    text_close = bind(lib, 'FPDFText_ClosePage', None, P)
    results = []
    start = time.perf_counter_ns()
    init()
    init_us = (time.perf_counter_ns() - start) // 1000
    try:
        for path in documents:
            require(path.is_file() and 0 < path.stat().st_size <= MAX_BYTES, 'Invalid document size')
            before = digest(path)
            start = time.perf_counter_ns()
            doc = load(str(path.resolve()).encode(), None)
            opened = (time.perf_counter_ns() - start) // 1000
            require(doc, 'PDFium refused document: ' + path.name)
            try:
                pages = count(doc)
                require(0 < pages <= 10000, 'Invalid page count')
                samples = []
                for index in sorted({0, pages // 2, pages - 1}):
                    start = time.perf_counter_ns()
                    page = load_page(doc, index)
                    page_us = (time.perf_counter_ns() - start) // 1000
                    require(page, 'Page open failed')
                    try:
                        width, height = pw(page), ph(page)
                        require(0 < width <= 100000 and 0 < height <= 100000, 'Invalid page geometry')
                        scale = min(WIDTH / width, HEIGHT / height)
                        w, h = max(1, int(width * scale)), max(1, int(height * scale))
                        text = text_load(page)
                        require(text, 'Text page load failed')
                        try:
                            chars = text_count(text)
                            require(0 <= chars <= 1_000_000, 'Invalid glyph count')
                        finally:
                            text_close(text)
                        timings, hashes = [], []
                        for _ in range(3):
                            image = bitmap(WIDTH, HEIGHT, 0)
                            require(image, 'Bitmap allocation failed')
                            try:
                                require(fill(image, 0, 0, WIDTH, HEIGHT, 0xffffffff), 'Bitmap fill failed')
                                start = time.perf_counter_ns()
                                draw(image, page, (WIDTH - w) // 2, (HEIGHT - h) // 2, w, h, 0, 0)
                                timings.append((time.perf_counter_ns() - start) // 1000)
                                pitch = stride(image)
                                ptr = buffer(image)
                                require(ptr and WIDTH * 4 <= pitch <= WIDTH * 4 + 64, 'Unexpected bitmap extent')
                                hashes.append(hashlib.sha256(C.string_at(ptr, pitch * HEIGHT)).hexdigest())
                            finally:
                                free(image)
                        require(len(set(hashes)) == 1, 'Repeat render differs')
                        samples.append({'page': index, 'glyphs': chars, 'page_load_us': page_us,
                                        'render_us': timings, 'render_sha256': hashes[0]})
                    finally:
                        close_page(page)
                results.append({'document': path.name, 'sha256': before, 'bytes': path.stat().st_size,
                                'pages': pages, 'open_us': opened, 'samples': samples})
            finally:
                close(doc)
            require(digest(path) == before, 'Original source changed')
    finally:
        destroy()
    return {'scope': 'direct PDFium Linux x64 host; not Rust render cache, Android, or A5X',
            'library_sha256': digest(library), 'archive_sha256': expected, 'init_us': init_us,
            'peak_process_rss_kib_linux': resource.getrusage(resource.RUSAGE_SELF).ru_maxrss,
            'bitmap': [WIDTH, HEIGHT], 'documents': results,
            'render_count': sum(3 * len(row['samples']) for row in results)}


if __name__ == '__main__':
    library, archive, output, *docs = map(Path, sys.argv[1:])
    report = render_corpus(library, archive, docs)
    output.write_text(json.dumps(report, indent=2) + '\n')
    print(f"PASS: {len(docs)} PDFs, {report['render_count']} deterministic direct PDFium renders")
