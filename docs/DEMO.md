# Demo script and viva preparation

For presenting Proofly and answering questions about it.

Two things make a demo go badly: a path that was never rehearsed, and a
question about *why* something was built that way. This covers both.

---

## Before the day

### 1. The accounts

The database has been wiped and reseeded, so these are the only accounts that
exist. All three demo accounts share the password `ProoflyDemo1`.

| Name | Email | Role | Use it for |
|---|---|---|---|
| Proofly Administrator | `admin@proofly.test` | ADMIN | Users and Audit screens |
| Demo Reviewer | `reviewer@proofly.test` | MANAGER | Approving and rejecting |
| Demo Author | `author@proofly.test` | EMPLOYEE | Authoring; shows the restricted view |

The administrator's password is the one chosen when the backend was last
started — it is not written down anywhere, here included.

`ProoflyDemo1` is fine for a local demo but should never leave this machine.
If the project is ever deployed, change both demo passwords first.

### 2. The seeded documents

Four documents, all owned by Demo Author, one in each state worth showing:

| Document | State | What it demonstrates |
|---|---|---|
| **Employee Handbook** | APPROVED, v2 | The full cycle: two versions, submitted, approved with comments |
| **Travel Policy** | REJECTED, v1 | A rejection carrying the reviewer's reasons, editable again |
| **Project Charter: Orchard** | DRAFT, v2 | Free to drive live — submit it during the demo |
| **Data Retention Policy** | PENDING_APPROVAL, v1 | Already in the reviewer's queue — approve or reject it live without needing the author to submit first |

All of it was created through the real API, so the version history, approval
records, notifications and audit trail are genuine rather than inserted.

**The Employee Handbook is the one to compare.** Versions 1 and 2 differ by
two lines becoming three, in the middle of the file, with unchanged content
above and below. That shape is deliberate: a diff where everything changed
looks like noise and proves nothing, whereas a small change surrounded by
matched context shows the line-matching actually working.

If you need the source text of any seeded version back, download it from the
application itself — every version is retained and downloadable from the
document detail page, including superseded ones. There is no separate copy to
keep track of, which is rather the point of the system.

### 3. Check it starts

Do a cold start the night before, not ten minutes beforehand. The backend
needs `JWT_SECRET` and `DB_PASSWORD` set in its own PowerShell window — a
fresh window will not have them, and that is the single most likely thing to
go wrong. The commands are in [SETUP.md](SETUP.md) step 3.

Rehearse it from a **fresh clone** at least once. A folder that has already
been built hides every missing prerequisite.

### 4. Know your token lifetime

**Tokens last 15 minutes.** A demo that sits idle will bounce you to the login
screen mid-sentence. If that happens, say "that's the session expiring, which
is deliberate" and sign back in — it is a feature, but only if you name it
before the examiner does.

---

## Demo day: the fifteen minutes before

Start early. Everything here is slow exactly once, and that once must not be
while someone is watching.

**T-15 — MySQL.** Confirm the service is running, not just installed:

```powershell
Get-Service -Name "MySQL*"
```

`Running` is what you want. If it says `Stopped`, start it from Services and
give it a moment before the backend tries to connect.

**T-12 — the backend.** A fresh PowerShell window in `backend`, the three
variables from [SETUP.md](SETUP.md) step 3, then:

```powershell
.\mvnw.cmd spring-boot:run
```

Wait for `Started ProoflyBackendApplication` before touching anything else.
Leave the window open and visible — if a question gets technical, the live log
is a better answer than a description of it.

**T-8 — the frontend.** A second PowerShell window in `frontend`:

```powershell
npm run dev
```

`npm install` should already have been run. It is not a thing to do now.

**T-5 — the browser, and the one trick worth knowing.**

The token lives in `localStorage`, which is per browser profile. So a normal
window and a **private window** are two independent sessions, and you can be
signed in as two different people at once:

| Window | Account | Sitting on |
|---|---|---|
| Normal | `author@proofly.test` | Documents |
| Private | `reviewer@proofly.test` | Approvals |

That removes the clumsiest part of the whole demo — signing out and back in to
switch roles, four times, while talking. Alt-Tab instead.

**T-2 — the room.** Power plugged in. Notifications off (Win+N, Focus
assistant, or just Do Not Disturb). Every unrelated window closed. This guide
open on a phone or second screen, not on the screen being presented.

### Do not, in front of anyone

- `npm install` — minutes of scrolling output
- The **first ever** `.\mvnw.cmd` run — it downloads Maven itself
- A cold MySQL start
- Signing in more than fifteen minutes before you begin; the token expires

### If you only have two minutes

Sign in as the author, open the Employee Handbook, hit **Compare**. The diff
is the thing people remember. Everything else is supporting material.

---

## The demo, in order

Roughly eight minutes. Each step builds on the one before, so the order
matters.

### 1. Sign in — 30 seconds

Sign in as the employee. Mention in passing that the password is BCrypt-hashed
and the server returns a JWT that expires in fifteen minutes.

### 2. Upload a document — 1 minute

Upload a `.txt` file. Point out that the file is **not** stored in MySQL — it
goes to disk, and the database holds a row pointing at it, with a SHA-256
checksum.

> If asked why: databases are poor at large binaries. They bloat backups and
> every read pulls the blob through the connection.

### 3. Add a version, then compare — 2 minutes

**This is the centrepiece.** Upload a changed version with a change note, then
open **Compare** between version 1 and version 2.

Say while it renders: the diff is a longest-common-subsequence algorithm
written by hand, with no library, and both versions' line numbers are shown so
you can see where content moved rather than only what changed.

### 4. Restore an old version — 1 minute

Restore version 1 and let them watch it become **version 3**.

> "Restore appends rather than rewinds. Version 1 and 2 are both still there.
> History only moves forwards — that's what makes it an audit-safe system
> rather than a file share."

This single behaviour is the clearest evidence of deliberate design.

### 5. Submit for review — 1 minute

Submit to the reviewer. Show that **New version** and **Restore** have now
disappeared, and that the status is PENDING APPROVAL.

> "Submitting freezes the content. A reviewer has to be able to trust that the
> bytes they approved are the bytes on record."

### 6. Switch to the reviewer and reject — 1 minute

Sign in as the manager. Show the queue, open the request, and reject it **with
comments**. Try rejecting with an empty box first — it is refused, because the
author needs to know what to fix.

Point out the notification bell on the author's side.

### 7. Revise and approve — 1 minute

Back as the author: the document is REJECTED and editable again. Upload a
corrected version, resubmit, then approve it as the manager. Show the review
history carrying both decisions.

### 8. The admin screens — 1 minute

As the admin, show **Users**, then **Audit**. Filter the trail by action to
pull out the whole story of the document you just drove.

> "The audit log is append-only. There is no endpoint anywhere that edits or
> deletes an entry, and the actor's email and role are stored as they were at
> the time, so a later rename can't rewrite history."

### 9. Show a rule being enforced — 30 seconds

Worth more than any feature, and worth rehearsing because the first half looks
like nothing happening.

Sign in as the employee and type `/users` into the address bar. The app
**silently snaps back to Documents** — say what just happened, or it reads as a
broken link rather than a guard.

Then show the half that actually matters. With the employee's token, call the
API directly:

```powershell
curl.exe -i http://localhost:8080/api/users -H "Authorization: Bearer <employee-token>"
```

Type `curl.exe`, with the extension. In PowerShell plain `curl` is an alias
for `Invoke-WebRequest`, which takes different arguments and raises a
terminating error on a 403 instead of printing it — turning the point you are
making into a red stack trace.

```
HTTP/1.1 403 Forbidden
{"status":403,"message":"You do not have permission to access this resource.","path":"/api/users"}
```

> "The frontend hiding the link is cosmetic — anyone can bypass it by typing a
> URL or calling the API. This is the rule that actually protects the data, and
> it's enforced again on the server."

Being able to attack your own application and show it holding is the strongest
thing you can demonstrate. Have the token copied to a text file beforehand;
`/api/users/me` still returns 200 for the same token, which proves it is a
valid session being refused on role, not a broken one.

---

## Questions you should expect

### "Walk me through what happens when you log in."

The password goes to `POST /api/auth/login`. `AuthService` loads the user by
email and compares the submitted password against the stored BCrypt hash — the
hash is never reversed, the candidate is hashed with the same salt and
compared. If it matches and the account is active, `JwtService` signs a token
with HS256 containing the user's email as the subject and a fifteen-minute
expiry. Every later request carries it in the `Authorization` header, and a
filter validates the signature, loads the user, checks they are still active,
and puts them into the security context.

Nothing is stored server-side. The token *is* the session.

### "Why JWT rather than sessions?"

Nothing to replicate across servers, and no session store. The honest trade-off
is that a stateless token cannot be revoked — which is exactly why an admin
password reset does not end existing sessions in this system. Closing that
needs a token-version column compared on every request.

**Say the trade-off out loud.** Knowing the weakness is the better answer.

### "How do you stop a user reading someone else's document?"

Two independent layers. `@PreAuthorize` handles role rules; ownership checks
inside the services handle the rest, because "your own documents" is not
something a role can express.

A caller who may not see a row gets **404, not 403** — a 403 would confirm the
id exists, which lets someone map out other people's documents by probing ids.

### "What stops someone registering as an admin?"

Registration always creates an EMPLOYEE. The role is not a field the caller can
set — that is the self-promotion hole, and it is why admin creation lives
behind an admin-only endpoint.

### "What if someone uploads a malicious file?"

Several guards, and one acknowledged gap.

The uploaded filename is **never** used as a path — files are written as a
random UUID plus the extension, so `../../etc/passwd` is not a path we ever
follow. There is an extension allow-list, the browser's content type is not
trusted, and downloads are always sent as attachments with `nosniff` so nothing
renders in the browser.

The gap: **no content inspection.** A `.txt` holding arbitrary bytes is
accepted. Real validation means a library like Apache Tika checking the actual
content against the extension.

### "Why MySQL and not MongoDB?"

The data is relational and the integrity rules matter — a version belongs to
exactly one document, an approval to exactly one version. Foreign keys and
transactions enforce that. A document store would push those rules into
application code, where they can be forgotten.

### "What happens if the server crashes mid-upload?"

The file is written before the database row that references it, so a failure in
between would leave an orphaned file. `FileStorageService` registers a
transaction hook that deletes the file if the transaction does not commit.
`FileStorageRollbackTest` covers it.

### "How did you test it?"

135 tests across 13 classes. The integration tests run the **real security
filter chain** — real tokens, real filters, real `@PreAuthorize` — and assert
on status codes, so a rule that stops being enforced fails a test instead of
quietly passing. Both branches of every access rule are covered: the role that
is allowed and the role that is refused.

They run against H2 with no MySQL and no environment variables, so a fresh
clone can run them immediately.

### "What would you do next?"

The five gaps in [DEPLOYMENT.md](DEPLOYMENT.md), most important first:

1. **Rate limiting on sign-in.** Failed attempts are audited but not slowed,
   so nothing stops password guessing.
2. **Tokens out of `localStorage`** into an httpOnly cookie, so a script on the
   page cannot read them.
3. **Token invalidation on password change.**
4. Content inspection on uploads.
5. Refresh tokens, so sessions do not die every fifteen minutes.

Having a ranked list with reasons is a much better answer than claiming it is
finished.

---

## If something breaks

**Bounced to the login screen** — the token expired. Say so and sign in again.

**Everything returns an error** — the backend has stopped. Check its terminal.

**An upload fails** — wrong extension or over 10 MB.

**A page is blank** — check the browser console, but do not debug live. Say
what should have happened, carry on, and come back to it.

Do not apologise repeatedly for a glitch. Name it once, explain what it should
do, and move on.

---

## The one-sentence description

> Proofly is a document version control and approval system: every document
> keeps its full history, any two versions can be compared line by line,
> changes are routed to a reviewer for approval, and every action is written to
> an append-only audit trail.

If you only remember one thing, make it **restore appends, it never rewinds**.
It is the detail that shows the system was designed rather than assembled.
