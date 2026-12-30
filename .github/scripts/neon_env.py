"""Turns the connection string of Neon into the settings of the application.

Usage: NEON_DATABASE_URL=postgresql://user:password@host/database neon_env.py <env file>

Writes a file for "docker run --env-file" and masks the decoded password in the log.
"""

import os
import sys
from urllib.parse import parse_qs, unquote, urlsplit


def settings(url):
    parts = urlsplit(url.strip())
    database = parts.path.lstrip("/")
    if (
        parts.scheme not in ("postgresql", "postgres")
        or not (parts.hostname and parts.username and parts.password and database)
    ):
        raise ValueError("NEON_DATABASE_URL must look like postgresql://user:password@host/database")
    if "-pooler." in parts.hostname:
        raise ValueError("NEON_DATABASE_URL must be the address without connection pooling")
    port = f":{parts.port}" if parts.port else ""
    ssl_mode = parse_qs(parts.query).get("sslmode", ["require"])[0]
    return {
        "SPRING_DATASOURCE_URL": f"jdbc:postgresql://{parts.hostname}{port}/{database}?sslmode={ssl_mode}",
        "SPRING_DATASOURCE_USERNAME": unquote(parts.username),
        "SPRING_DATASOURCE_PASSWORD": unquote(parts.password),
    }


def main():
    try:
        values = settings(os.environ["NEON_DATABASE_URL"])
    except ValueError as error:
        # The message never contains the address, because the address contains the password.
        message = str(error) if str(error).startswith("NEON_DATABASE_URL") else "NEON_DATABASE_URL is not valid"
        sys.exit(f"::error::{message}")
    print(f"::add-mask::{values['SPRING_DATASOURCE_PASSWORD']}")
    with open(sys.argv[1], "w", encoding="utf-8", newline="\n") as file:
        file.writelines(f"{name}={value}\n" for name, value in values.items())


if __name__ == "__main__":
    main()
