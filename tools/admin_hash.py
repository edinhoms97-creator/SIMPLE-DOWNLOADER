#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Gera os hashes das credenciais do painel administrativo (usuario e senha).

Uso:
    python3 tools/admin_hash.py <usuario> <senha>

Copie o resultado para app/src/main/java/com/smarted/simpledownloader/util/AdminAuth.java
(substituindo USER_HASH e PASS_HASH). O algoritmo e o mesmo usado pelo app:
SHA-256 aplicado 4096 vezes sobre (sal + valor).
"""
import hashlib
import sys

SALT = "smarted-simple-downloader-v1"
ITERATIONS = 4096


def admin_hash(value: str) -> str:
    data = (SALT + value).encode("utf-8")
    for _ in range(ITERATIONS):
        data = hashlib.sha256(data).digest()
    return data.hex()


def main() -> int:
    if len(sys.argv) != 3:
        print(__doc__)
        return 1
    user, password = sys.argv[1], sys.argv[2]
    print('USER_HASH = "%s"' % admin_hash(user))
    print('PASS_HASH = "%s"' % admin_hash(password))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
