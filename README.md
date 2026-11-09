# MAWA — Mastodon Analysis Web App

A Play Framework (Java) web application that retrieves public Mastodon posts by
hashtag through the Mastodon REST API, analyses them, and presents the results
through a web interface.

---

## Team

| Member | Individual task (§4.3) |
|---|---|
| Vedant Patel | models.Post readability (Flesch–Kincaid Grade Level, Flesch Reading Ease) |
| Om Patel | Statistical analysis |
| Vatsal Raviya | Sentiment analysis |
| Ajita Jane Antony Vincent | Word statistics |
| Jeyasurya Chandrasekaran | Author analysis |

---

## Prerequisites

| Requirement | Notes |
|---|---|
| JDK 17 or 21 | `java -version` to check. macOS: `brew install openjdk@21` |
| sbt | macOS: `brew install sbt`. Verify with `sbt --version` |
| Mastodon access token | Shared among teammates |

An IDE is optional.Play projects are built and run from sbt either way, not from an IDE run button.

---

## Installation

```bash
git clone <this-repository-url>
cd mawa
```

## Configuring the Mastodon instance and access token

The application reads its Mastodon settings from **environment variables** and
never from source code, as Section 3 of the project requires.

1. create .env file in root directory:

2. Open `.env` and fill in the token you were given:

   ```
   MASTODON_INSTANCE=https://mastodon.social
   MASTODON_ACCESS_TOKEN=<the team token>
   ```

3. Confirm git is ignoring it — this must print a `.gitignore` rule:

   ```bash
   git check-ignore -v .env
   ```

`conf/application.conf` names these two variables but contains no credential, so
it is safe to commit. The token is used with the `read:statuses` scope only.

## Running the application

```bash
set -a && source .env && set +a
sbt run
```

Then open <http://localhost:9000>.

`set -a` exports the sourced variables so that sbt — and therefore Play — can
see them. Without it the application starts but reports that no token is
configured.

The first run downloads Play, Scala and all dependencies; expect several
minutes. Later runs are fast. Play hot-reloads on save, so editing a Java file
or a template and refreshing the browser is enough — no restart. Changes to
`build.sbt` do require `reload` in the sbt shell.

## Using the application

Enter a hashtag **without** the `#` character (for example `java`) and press
Search.

---

## Architecture

To be completed (Section 9.3 requires an architecture diagram, Section 9.4 a short design
document).

## Assumptions and limitations

To be completed (Section 9.2).
