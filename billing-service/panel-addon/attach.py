"""Install/remove the renewal widget on a host-mounted subscription HTML template."""
import argparse
import os
import re
import tempfile
from pathlib import Path
from urllib.parse import urlsplit

START = "<!-- pg-renew:start -->"
END = "<!-- pg-renew:end -->"


def widget(origin):
    if not re.fullmatch(r"https://[a-zA-Z0-9.-]+(?::[0-9]+)?", origin):
        raise ValueError("Use an HTTPS billing origin without a path")
    url = urlsplit(origin)
    if not url.hostname or url.port == 0:
        raise ValueError("Invalid host or port")
    port = f":{url.port}" if url.port and url.port != 443 else ""
    source = Path(__file__).with_name("widget.html").read_text(encoding="utf-8")
    return source.strip().replace("__PAYMENT_ORIGIN__", f"https://{url.hostname}{port}")


def render(source, origin):
    if source.count(START) != source.count(END) or source.count(START) > 1:
        raise ValueError("Unexpected widget markers, inspect template")
    if START in source:
        before, _, rest = source.partition(START)
        if END not in rest:
            raise ValueError("Unexpected marker order")
        source = before + rest.partition(END)[2]
    if origin is None:
        return source
    ends = list(re.finditer(r"</body\s*>", source, re.IGNORECASE))
    if len(ends) != 1:
        raise ValueError("Expected one closing body tag in the HTML template")
    index = ends[0].start()
    return source[:index] + widget(origin) + source[index:]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("template", type=Path, nargs="?")
    parser.add_argument("--javascript", action="store_true", help="Print the local script for an Nginx installation")
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--payment")
    mode.add_argument("--remove", action="store_true")
    args = parser.parse_args()
    if args.javascript:
        if args.template or not args.payment:
            parser.error("--javascript requires --payment and no template")
        print(widget(args.payment).split("<script>", 1)[1].split("</script>", 1)[0].strip())
        return
    if not args.template:
        parser.error("Provide the subscription HTML template path")
    path = args.template.resolve(strict=True)
    old = path.read_bytes()
    new = render(old.decode("utf-8"), args.payment).encode("utf-8")
    if new == old:
        print("Already up to date")
        return
    info = path.stat()
    with tempfile.NamedTemporaryFile(dir=path.parent, delete=False) as out:
        temp = Path(out.name)
        try:
            out.write(new)
            out.flush()
            os.fchown(out.fileno(), info.st_uid, info.st_gid)
            os.fchmod(out.fileno(), info.st_mode & 0o777)
            os.fsync(out.fileno())
            os.replace(temp, path)
        finally:
            temp.unlink(missing_ok=True)
    print("Updated", path)


if __name__ == "__main__":
    main()
