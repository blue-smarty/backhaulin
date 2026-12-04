# Backhaulin

Backhaulin is a standalone backhaul planning application extracted from
[parcel-tracker-gps](https://github.com/blue-smarty/parcel-tracker-gps) at commit
`370a4c0b0140e6d7737fb59ea51c80e027b7cd38`. It includes a Spring Boot API,
PostgreSQL database, and browser workspace. It does not connect to parcel-tracker,
import its accounts or data, or automatically generate legs from deliveries.

## Install with Docker Compose (Linux/macOS)

Install Docker Desktop or Docker Engine with the Compose v2 plugin, start Docker,
then run this from the repository root:

```sh
./install.sh
```

The installer checks Docker, generates a database password, prompts for the
administrator credentials and application port, and creates a user-only `.env`
file. It builds and starts the app and PostgreSQL in the background. An existing
`.env` is preserved. Open `http://localhost:8080/` unless you selected another
port. See the manual setup steps below to configure the environment yourself.

## Run locally with Docker Compose (manual setup)

Install Docker with the Compose plugin, then from the repository root:

```sh
cp .env.example .env
```

Edit `.env` to set a database password, an administrator username and an
administrator password (12 or more characters, at most 72 UTF-8 bytes).
Choose a different `BACKHAULIN_PORT` if port 8080 is already in use. The file is
gitignored; do not share or commit it.

```sh
docker compose up --build -d
docker compose logs -f app
```

Open `http://localhost:8080/` (or the configured port). The web port binds only
to localhost and the database is not exposed on the host. Compose waits for
PostgreSQL to be ready and Flyway initializes a fresh database automatically.
Database data persists in the `postgres_data` Docker volume across restarts.
Stop the containers with `docker compose down`; this preserves the volume.
Changing `DATABASE_PASSWORD` in `.env` after the volume is initialized does not
change the PostgreSQL user's password: update the database password separately
before changing the environment variable. The administrator credentials come
from the environment and changes take effect after recreating the app container
with `docker compose up -d`.

This configuration is for local development, not production: it serves HTTP
without TLS. Do not expose it to untrusted networks.

## Run without Docker

Install Java 17 or later, Maven, and PostgreSQL. Create an empty database and a
database user with permission to create tables, indexes, functions and triggers.
Configure these environment variables before starting:

| Variable | Purpose |
| --- | --- |
| `DATABASE_URL` | JDBC URL; default `jdbc:postgresql://localhost:5432/backhaulin` |
| `DATABASE_USERNAME` | Database user; default `backhaulin` |
| `DATABASE_PASSWORD` | Database password |
| `BACKHAULIN_ADMIN_USERNAME` | Initial administrator username |
| `BACKHAULIN_ADMIN_PASSWORD` | Administrator password: at least 12 characters and at most 72 UTF-8 bytes |
| `PORT` | HTTP port; default `8080` |

Use a fresh database: Flyway creates the standalone schema at startup. No migration
of existing parcel-tracker accounts, passwords, loads, or audit records is provided.
Keep credentials in a secret manager or environment, not in source control.

```sh
cd backend
mvn test
mvn spring-boot:run
```

Open `http://localhost:8080/`. Shippers register on the sign-in page. Drivers
can apply from the driver sign-in page; an administrator reviews applications
in the workspace before an account can sign in. The administrator must
independently verify each licence and notify the driver of the decision; the
application does not send notifications. Copy the contact email before deciding:
application details, including the licence number and contact email, are deleted
on approval or rejection. The approved account retains only the driver ID and
password hash. Administrators may also create driver and dispatcher accounts
directly in the workspace.

The optional licence-image OCR runs in the browser using locally served
Tesseract.js assets. The image and raw recognized text are not uploaded or saved;
only the reviewed form fields are submitted. OCR is not identity or licence
verification, and manual entry is always available. To prepare OCR assets for a
non-Docker installation, install Node.js and run `npm ci --ignore-scripts` and
`npm run prepare-ocr` in `backend` before building or starting the application.
Docker Compose prepares these assets during its build.

Drivers submit their fatigue availability. Administrators or dispatchers register
active trucks, create empty legs, configure lane floors, review shipper-submitted
loads, and create offers. Shippers provide freight type, equipment, temperature
when applicable, unit count, dangerous-goods details, and pickup/delivery windows.
Loads with all required shipper declarations enter dispatcher review and cannot
be matched until approved; rejected loads retain a reason visible to the shipper.
Shippers can accept, decline, or counter offers after approval.

Signed-in users can choose a light or dark theme and a comfortable or compact
workspace layout. These preferences are saved to the account and follow the user
across devices. Administrators can also configure the shared brand name, logo,
accent color, landing and workspace copy, footer message, and page width from the
dispatch workspace. Required operational validation and safety declarations are
not configurable.

## Mobile app

An Expo-based Android and iOS app is available in [`mobile/`](mobile/). It
connects to the same Backhaulin server and supports shipper load and offer
management, dispatcher load review, and driver fatigue availability. See
[`mobile/README.md`](mobile/README.md) for device setup and server connection
instructions.

Administrators and dispatchers can preview ranked candidates with
`GET /api/backhaul/offers/suggestions`. Results include a suggested rate at
least equal to both the shipper's requested rate and the configured lane floor.
The score weights rate fit (60 points) and operational readiness (40 points:
empty-leg/fatigue record freshness and available work hours). Suggestions omit
lane-mismatched, stale, unavailable, or truck/fatigue-ineligible pairs. They
remain advisory: dispatchers must still provide route-access evidence and a
feasible work/elapsed-time plan when creating an offer, where all constraints
are checked again.

Empty legs are available immediately, have a manually entered origin and
destination, and become ineligible after four hours. A driver can have only one
available leg; creating another expires a stale leg first. Matching uses the
leg's origin and destination rather than the truck's home base.

The API uses HTTP Basic authentication and a CSRF token from `GET /api/csrf`
for state-changing requests. The browser stores credentials in tab-scoped
session storage and sends them with requests; use HTTPS in production and protect
the application against untrusted scripts. The configured administrator is an
environment-based account. Password reset and account migration are not
implemented; staff account management is available under `/api/admin/`.

## Safety limitations

This is operational decision support, **not** certification of Chain of
Responsibility or NHVAS compliance. Driver availability and work-diary references
are self-reported, not integrated with an approved EWD. The fatigue gate checks
reported availability against Standard Hours ceilings and the reported next-rest
limit; it does not calculate all rolling work/rest windows or mandatory breaks.
Route-access references are not independently verified. The application does not
calculate an NHVR-approved route or check road restrictions, permits, mass
distribution, axle groups or load restraint. Independently validate the route and
operating plan using [NHVR work/rest hours](https://www.nhvr.gov.au/safety-accreditation-compliance/fatigue-management/work-and-rest-hours),
[Chain of Responsibility](https://www.nhvr.gov.au/safety-accreditation-compliance/chain-of-responsibility),
and applicable state requirements before dispatch. Shipper declarations do not
transfer or discharge any party's duties. Payments are not collected.
