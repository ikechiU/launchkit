# LaunchKit

**The part of a SaaS that comes before the first feature: workspaces, teams and roles, with each company's data kept apart by the database itself.**

Java 21, Spring Boot, PostgreSQL and React. Try it at [launchkit.ikechi.dev](https://launchkit.ikechi.dev): the demo needs no sign-up.

- [x] Workspaces, roles and data separation
- [x] Email invites and an activity log
- [x] Plans and limits
- [x] Stripe subscriptions (test mode)
- [x] One-click demo workspaces, deleted after 48 hours
- [x] Confirmed sign-up, account deletion and a privacy page
- [x] Live at [launchkit.ikechi.dev](https://launchkit.ikechi.dev)

## How companies are kept apart

1. **One way in.** Every request for a workspace goes through [`WorkspaceAccess`](backend/src/main/java/dev/ikechi/launchkit/workspace/WorkspaceAccess.java), which checks the person's role in the database. Someone who is removed is out at once, even with a valid token. A workspace you don't belong to looks the same as one that doesn't exist.
2. **Postgres checks again.** Row-level security hides every other workspace's rows ([the rules](backend/src/main/resources/db/migration/V2__workspaces.sql)). A query that forgets its filter returns nothing extra, and a request that never says which workspace it is about sees nothing.
3. **It refuses to run unprotected.** Postgres never applies these rules to a superuser, so the application won't start as one.

[`SeparationTests`](backend/src/test/java/dev/ikechi/launchkit/workspace/SeparationTests.java) tries to break in through the API and with raw SQL. It also fails if a new table belongs to a workspace but has no rules.

## Roles

| | Member | Admin | Owner |
|---|---|---|---|
| Work on projects | ✓ | ✓ | ✓ |
| Rename the workspace, manage members and admins | | ✓ | ✓ |
| Manage owners, delete the workspace | | | ✓ |

There is always at least one owner, even if two leave at the same moment. "Projects" is only an example feature, to be replaced by a real product.

## Accounts

- **An account exists only once its address is confirmed.** Sign-up asks for an address and nothing else. The emailed link leads to the name and password, so nobody can prepare an account on someone else's address and wait for them to confirm it.
- **Nobody can find out who has an account.** Signing up and "Forgot your password?" answer the same either way. Someone who already has an account is told so by email.
- **Links** work once, and a new one replaces the last. Sign-up links last 24 hours, password links one. Choosing a new password ends every other session.
- **"Delete my account and data"** asks for the password, then deletes the account at once with every workspace only that person is in, ending its subscription at Stripe. If other people still use a workspace and there is no other owner, it asks for one first.
- **Accounts nobody uses for 30 days are deleted**, never without an email 7 days before. A team they owned goes to the admin who has been there longest, or else the member.
- **Daily limits on email**: 5 to one address, 20 invites from one person, 100 in all.

[`AuthTests`](backend/src/test/java/dev/ikechi/launchkit/auth/AuthTests.java) and [`AccountTests`](backend/src/test/java/dev/ikechi/launchkit/account/AccountTests.java) cover this.

## Invites

- A link works once, for the invited address only, and expires after 7 days. Sending it again replaces the old link.
- The database keeps only a hash of the token. In the link it comes after the `#`, so it never reaches a server's log.
- A workspace can send 20 invites a day, counted under a lock so that simultaneous requests can't get past it.
- The link goes only to the invited address. Not even the person who sent it can see it. Someone new can sign up straight from the invite, because reading it already proves the address is theirs.
- Names are written by strangers, so in an email they are stripped of anything a mail program would turn into a link.

## Plans

| | Free | Pro | Business |
|---|---|---|---|
| Price a month | $0 | $19 | $49 |
| People, counting unanswered invites | 5 | 10 | 50 |
| Projects | 3 | 50 | no limit |

The numbers live in one place, [`Plan`](backend/src/main/java/dev/ikechi/launchkit/plan/Plan.java). Owners change the plan and pay through Stripe.

- **Limits hold when requests race.** Counting and adding happen with the workspace locked, so two people can't both take the last place.
- **A smaller plan never deletes anything.** The workspace keeps what it has and can't add more until it is under the limit.
- **Old invites can't get around it.** One sent on a bigger plan waits until there is room.

[`PlanTests`](backend/src/test/java/dev/ikechi/launchkit/plan/PlanTests.java) covers all three.

## Payments

Owners pay on Stripe's page, so card details never reach LaunchKit. It is a demo and **runs only with test keys**: with a live key it refuses to start.

- **Stripe is asked, not believed.** A message from Stripe must carry a valid, recent signature, and even then it is only a hint that something changed. LaunchKit locks the workspace and asks Stripe what is true now. Messages that come twice, late or in the wrong order can't leave a wrong plan behind.
- **Nobody pays twice.** A workspace has at most one page open for paying. Choosing again closes the last one first.
- **Cancelling keeps the paid month**, and can be taken back until it ends. A dearer plan charges the difference first, and doesn't change if the card is refused.
- **Deleting a workspace** ends its subscription and deletes the customer at Stripe.

To try it, put a test key from the [Stripe dashboard](https://dashboard.stripe.com/test/apikeys) in `backend/.env`, which git ignores:

```
STRIPE_SECRET_KEY=
STRIPE_WEBHOOK_SECRET=
```

The products, prices and invoice page are created in the Stripe account when they are first needed. The second line can stay empty on your own computer: LaunchKit also asks Stripe when you come back from paying. In production it is the signing secret of a webhook for `/api/v1/stripe/webhook` that sends `customer.subscription.created`, `customer.subscription.updated` and `customer.subscription.deleted`.

[`BillingTests`](backend/src/test/java/dev/ikechi/launchkit/plan/BillingTests.java) covers the rules with a payment company in memory. [`StripePaymentsTests`](backend/src/test/java/dev/ikechi/launchkit/plan/StripePaymentsTests.java) sends the real requests to Stripe's own test server.

## The demo

One click makes a private demo: two workspaces, three people, some history and an invite that is waiting for an answer. The visitor can become the owner, the admin or the member at any time.

- **Nothing special is switched on.** The three are ordinary users without a password, so every rule applies to them as it does to everyone. Switching needs the session cookie and only works within the same demo.
- **It is deleted after 48 hours**, with the workspaces the visitor made in it. Subscriptions at Stripe end first. If Stripe doesn't answer, that demo is tried again 15 minutes later, and the others aren't held up.
- **It stays in its box.** Demo people and real accounts can't share a workspace. Invites in a demo are never emailed: the visitor reads them under **Emails**, and one click makes them the person who was invited, even if a real account has that address.

[`DemoTests`](backend/src/test/java/dev/ikechi/launchkit/demo/DemoTests.java) covers this.

## Activity log

Each entry is saved together with the change it describes, so neither exists without the other. The application's database user can add entries and read them, but row-level security gives it no way to edit or delete one. The log goes only when its workspace is deleted. [`InviteTests`](backend/src/test/java/dev/ikechi/launchkit/invite/InviteTests.java) covers both.

## Run it

Needs Java 21, Node 22 and Docker.

```bash
docker run -d --name launchkit-db -p 5432:5432 -e POSTGRES_PASSWORD=dev -v "$PWD/backend/src/test/resources/ordinary-user.sql:/docker-entrypoint-initdb.d/ordinary-user.sql:ro" postgres:16-alpine
```

```bash
cd backend && ./gradlew bootRun
```

```bash
cd frontend && npm install && npm run dev
```

Links in emails lead to `http://localhost:5173`. Set `APP_PUBLIC_URL` to change that.

Email is off until `APP_MAIL_ENABLED=true`. Until then, look for the links in the backend's log. To send for real, through Mailjet:

| Variable | |
|---|---|
| `APP_MAIL_ENABLED` | `true` |
| `APP_MAIL_FROM` | `LaunchKit <hello@example.com>`, an address Mailjet has verified |
| `MAILJET_API_KEY`, `MAILJET_SECRET_KEY` | from Mailjet |
| `APP_MAIL_ONLY_TO` | optional: nobody else is sent anything |

To put it on a server, see [`deploy/README.md`](deploy/README.md).

Tests: `./gradlew test` in `backend` (starts its own Postgres) and `npm test` in `frontend`.
