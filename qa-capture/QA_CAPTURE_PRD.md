# QA Capture --- Product Requirements Document

**Status:** Working PRD\
**Stage:** MVP / Internal Validation\
**Primary Goal:** Replace fragmented Teams-based QA reporting with a
fast, evidence-first testing workflow.

------------------------------------------------------------------------

## 1. Product Summary

QA Capture is a mobile-first QA testing and issue-management platform
designed around one principle:

> **Reporting and resolving issues should be thorough without being
> tedious.**

Today, testers often report problems using cropped screenshots and short
Teams messages. This leaves developers without enough context, causes
suggestions and improvements to be counted as errors, creates repeated
back-and-forth between project managers and developers, and leaves the
organization without structured historical QA data.

QA Capture reduces the amount of manual documentation required from
testers. Testers can record a testing session, narrate naturally, mark
issues as they occur, and continue testing. The system turns those
marked moments into structured issue drafts.

The longer-term product expands this capture workflow into a complete QA
feedback, resolution, verification, and product-quality intelligence
platform.

------------------------------------------------------------------------

# 2. Problems We Are Solving

## 2.1 Poor issue context

Current reports are often a screenshot plus a short description.

Developers are left asking:

-   What screen is this?
-   What happened immediately before this?
-   What action triggered it?
-   What was supposed to happen?
-   Which environment/device was being used?
-   Can the issue be reproduced?

The product should capture as much of this context automatically as
possible.

## 2.2 All feedback is treated as an error

Project feedback may actually be:

-   A genuine defect
-   An improvement
-   A feature request
-   An observation
-   A question
-   A content change

Counting everything as an error gives an inaccurate picture of
application quality and makes prioritization harder.

## 2.3 QA history is not structured

Teams conversations are useful for communication but poor as a permanent
QA database.

We need structured records that can eventually answer questions such as:

-   Which modules produce the most defects?
-   Which defect categories recur?
-   Which issues are frequently reopened?
-   How long do fixes take?
-   Which releases have the most problems?
-   What root causes repeatedly appear?

## 2.4 Weak fix accountability

A developer may be assigned 15 issues and report that all 15 are
complete when only 12 were actually addressed.

The system should distinguish:

**Developer says fixed** → **Fix submitted for verification** → **QA
verifies** → **Issue closed**

Developers should provide appropriate evidence of their fixes.

## 2.5 QA reporting is tiring

This is a core product requirement, not merely a UX preference.

The platform must not solve poor reporting by forcing testers to
complete long forms.

The product principle is:

> **Capture first, structure automatically, confirm quickly.**

------------------------------------------------------------------------

# 3. MVP Goal

## Replace Teams as the primary QA issue-reporting workflow

The MVP is **not** intended to replace Jira, build automated testing,
diagnose root causes automatically, or become a full observability
platform.

It should prove that the team can move from:

**Screenshot → Teams message → repeated questions → informal "fixed"
message**

to:

**Capture → structured issue → assignment → fix evidence →
verification**

with less effort.

------------------------------------------------------------------------

# 4. MVP Users

## Tester

Tests applications, captures problems, reviews generated issue drafts,
submits reports, and verifies fixes.

## Project Manager / QA Lead

Reviews submitted feedback, corrects classifications where necessary,
sets priority/severity, assigns developers, and monitors progress.

## Developer

Receives structured issues, reviews evidence, resolves problems,
provides fix evidence, and submits fixes for verification.

------------------------------------------------------------------------

# 5. MVP Tester Flow

## 5.1 Individual issue

1.  Tap **Report Issue**.
2.  Choose to record, upload existing evidence, or create a quick
    report.
3.  Reproduce the problem.
4.  Narrate naturally or enter a short description.
5.  Stop capture.
6.  System generates a draft report.
7.  Tester reviews the important fields.
8.  Submit.

## 5.2 Testing session

The primary mobile workflow:

1.  Select project/environment.
2.  Start Test Session.
3.  Begin screen recording and optional microphone narration.
4.  Leave QA Capture and test the target application normally.
5.  Mark an issue whenever something goes wrong.
6.  Optionally give a short voice/text explanation for that marker.
7.  Continue testing without ending the session.
8.  Stop the session.
9.  System creates separate draft issues from the markers.
10. Tester quickly reviews the drafts.
11. Submit individually or in bulk.

A single recording session can therefore produce many independent
reports.

------------------------------------------------------------------------

# 6. MVP Issue Requirements

A submitted issue ultimately needs:

-   **Title**
-   **What happened / actual result**
-   **Expected result**
-   **Evidence**
-   **Project/location/context**

The tester should not necessarily type all of these manually.

The system should automatically capture or generate as much as possible.

### Automatically captured where available

-   Reporter
-   Project
-   Environment
-   Device
-   Operating system
-   Date/time
-   Session timestamp
-   Recording evidence
-   Screen/device metadata

### Optional tester fields

-   Feedback classification
-   Defect category
-   Reproduction steps
-   Additional attachments
-   Additional notes

------------------------------------------------------------------------

# 7. Recording Strategy

The product should **not permanently upload entire testing sessions by
default**.

Conceptually, the tester records continuously. Technically, the system
should use temporary local recording and selective retention.

## Rolling-buffer model

1.  Screen capture is written in small local chunks.
2.  Only a recent rolling window is retained temporarily.
3.  Older unimportant chunks are discarded.
4.  When an issue is marked, nearby chunks are locked.
5.  The system preserves footage before and after the marker.
6.  Preserved issue footage is uploaded.
7.  Unmarked temporary footage is deleted.

Initial target:

-   Approximately 2-minute rolling local buffer
-   Preserve configurable footage before/after issue markers
-   Permanently retain only issue-related clips

This reduces storage cost and makes long testing sessions practical.

## Recovery requirement

Recording data should not live only in JavaScript memory.

Temporary chunks should be persisted locally so an interrupted session
can potentially be recovered.

A UI refresh/re-render must not erase already captured evidence.

------------------------------------------------------------------------

# 8. MVP AI Scope

AI exists to **remove administrative work**, not to control the QA
process.

## Included

### Narration transcription

Convert tester speech into text.

### Draft generation

Generate:

-   Issue title
-   Concise description
-   Expected result
-   Actual result
-   Reproduction steps where inferable

### Classification suggestions

Suggest the feedback type and, when applicable, defect category.

### Missing-context detection

Identify important missing information and ask only targeted questions.

Example:

> "What should have happened instead?"

## Excluded from MVP

-   Full video understanding
-   Automatic root-cause diagnosis
-   Automatic severity decisions
-   Automatic developer assignment
-   AI fix approval
-   AI closing issues
-   Employee performance scoring
-   Advanced historical AI analysis

------------------------------------------------------------------------

# 9. Feedback Classification

## Level 1 --- Feedback Type

Initial categories:

-   Defect
-   Improvement
-   Feature Request
-   Observation
-   Question
-   Content Change

Only genuine defects should directly contribute to defect counts.

## Level 2 --- Defect Category

When the feedback is a defect, suggested categories include:

-   Functionality
-   Validation
-   UI
-   UX
-   Backend/API
-   Performance
-   Permissions
-   Data
-   Integration
-   Compatibility
-   Accessibility
-   Security
-   Content

AI may suggest classifications, but humans can correct them.

------------------------------------------------------------------------

# 10. MVP Project Manager Flow

1.  Receive submitted feedback.
2.  Review AI-generated structure/classification.
3.  Correct where necessary.
4.  Set severity/priority.
5.  Assign developer.
6.  Monitor issue state.
7.  Review submitted fix evidence.
8.  Verify/reopen as appropriate.

The PM should primarily **review**, not manually organize every report
from scratch.

------------------------------------------------------------------------

# 11. MVP Developer Flow

1.  Open assigned issue.
2.  View original evidence at the relevant timestamp.
3.  Review expected/actual behaviour and reproduction steps.
4.  Work on the fix.
5.  Add a short fix note.
6.  Provide appropriate fix evidence.
7.  Submit the issue as **Ready for Verification**.

The developer does not directly mark an issue as QA-verified.

Fix evidence may include:

-   Short screen recording
-   Screenshot
-   Test output
-   API response
-   Other appropriate technical evidence

------------------------------------------------------------------------

# 12. MVP Verification Flow

The verifier sees the original problem and developer fix evidence
together.

Primary actions:

-   **Verified**
-   **Still Failing / Reopen**

Later versions may add richer partial-resolution workflows.

Issue history remains attached when reopened.

------------------------------------------------------------------------

# 13. MVP Status Model

A simple initial lifecycle:

**Draft → Submitted → Reviewed → Assigned → In Progress → Ready for
Verification → Verified / Reopened → Closed**

The exact statuses can be refined during implementation, but the
important rule is:

> **Fixed by developer is not the same as verified by QA.**

------------------------------------------------------------------------

# 14. MVP Platforms

## Mobile --- First Priority

React Native + TypeScript.

### Android first

Native capture functionality may use Kotlin for:

-   MediaProjection
-   Foreground recording service
-   Recording lifecycle
-   Local chunk management
-   Floating/notification issue controls where appropriate

React Native remains responsible for the main application UI and
business workflow.

### iOS

React Native application with Swift/ReplayKit integration for native
capture.

iOS follows the same business workflow but may use different marker
interactions because system-wide floating overlays are more restricted.

## Web Workspace

A responsive web application for:

-   PM review
-   Issue management
-   Developer workflow
-   Verification
-   Administration
-   Later analytics

## Chrome Extension

Added after the initial mobile workflow.

It will provide richer browser QA capture, including context such as
URLs, navigation, console errors, and failed network requests where
possible.

------------------------------------------------------------------------

# 15. Mobile Architecture

Feature-based structure while retaining Expo Router conventions.

``` text
qa-capture/
├── app/                         # Expo Router routes only
├── android/
├── ios/
├── src/
│   ├── features/
│   │   ├── capture/
│   │   ├── sessions/
│   │   ├── issues/
│   │   ├── projects/
│   │   ├── auth/
│   │   └── verification/
│   └── shared/
│       ├── components/
│       ├── hooks/
│       ├── services/
│       ├── types/
│       ├── utils/
│       └── constants/
├── assets/
├── scripts/
├── app.json
├── eas.json
├── package.json
└── tsconfig.json
```

`app/` handles routes.

`src/features/` contains business/features.

`src/shared/` contains genuinely cross-feature functionality.

------------------------------------------------------------------------

# 16. Initial Technical Direction

## Mobile

-   React Native
-   TypeScript
-   Expo Router
-   Expo Development Builds
-   Zustand
-   Native Android/iOS modules only where required

## Backend

-   FastAPI
-   PostgreSQL
-   SQLAlchemy
-   Alembic

## Media

-   Object storage for recordings/screenshots
-   Local temporary storage for active recording buffers
-   Background media processing
-   FFmpeg where server-side clip/transcoding work is required

## AI

A backend AI service responsible for transcription, report structuring,
classification suggestions, and missing-context detection.

------------------------------------------------------------------------

# 17. MVP Build Order

## Milestone 1 --- Capture proof of concept

Prove:

-   Start Android screen capture
-   Leave QA Capture
-   Record another application
-   Maintain reliable capture
-   Mark issue timestamps
-   Stop recording
-   Recover/use the resulting media

## Milestone 2 --- Rolling capture

Add:

-   Chunked local recording
-   Rolling temporary buffer
-   Issue-range preservation
-   Deletion of irrelevant footage
-   Basic interrupted-session recovery

## Milestone 3 --- Tester workflow

Add:

-   Projects/environments
-   Test sessions
-   Marker context/narration
-   Session review
-   Issue drafts
-   Submission

## Milestone 4 --- AI assistance

Add:

-   Transcription
-   Generated titles/descriptions
-   Expected/actual extraction
-   Reproduction steps
-   Classification suggestions
-   Missing-context prompts

## Milestone 5 --- QA workflow

Add:

-   PM review
-   Assignment
-   Developer resolution
-   Fix evidence
-   Verification/reopening

## Milestone 6 --- Internal rollout

Use the product during real QA work and measure whether it actually
reduces reporting and clarification effort.

------------------------------------------------------------------------

# 18. Explicitly Out of MVP Scope

Do not allow these features to delay initial rollout:

-   Full analytics suite
-   Automated testing
-   Playwright/Appium generation
-   Automatic bug fixing
-   Full desktop application
-   Application instrumentation SDK
-   Jira integration
-   GitHub/GitLab integration
-   Teams integration
-   Duplicate detection
-   Advanced root-cause AI
-   Full video AI analysis
-   Automated fix verification
-   Employee performance analytics

------------------------------------------------------------------------

# 19. Post-MVP Product Vision

The larger product becomes a complete **QA evidence, workflow, and
product-quality intelligence platform**.

## Capture layer

### Mobile

-   Android and iOS testing sessions
-   Screen recording
-   Voice narration
-   Multiple issue markers
-   Recovery
-   Offline/resumable capture
-   Selective evidence retention

### Browser

Chrome extension providing:

-   Tab/window recording
-   URL capture
-   Navigation history
-   Browser metadata
-   Click context
-   Console errors
-   Failed network requests
-   Screenshots
-   Issue markers

### Optional application SDK

For teams that want deeper instrumentation:

-   App version/build
-   Internal screen name
-   Safe application logs
-   API failure summaries
-   User role
-   Feature flags
-   Session correlation IDs

The SDK should remain optional so reporting still works without
application integration.

------------------------------------------------------------------------

# 20. Post-MVP Workflow Capabilities

## Advanced triage

-   Bulk classification
-   Confidence-based AI review
-   Duplicate detection
-   Similar-issue suggestions
-   Custom categories
-   Advanced severity/priority rules
-   Team-specific workflows

## Developer integrations

Potential integrations:

-   GitHub
-   GitLab
-   Jira
-   Azure DevOps
-   Microsoft Teams
-   Slack

Issues could link to commits, pull requests, deployments, and release
versions.

## Advanced verification

-   Original-vs-fix evidence comparison
-   Partial fixes
-   Retest requests
-   Multiple verification attempts
-   Regression tracking
-   Release verification

------------------------------------------------------------------------

# 21. Long-Term QA Intelligence

Once sufficient structured QA history exists, the platform can provide
analytics such as:

-   Defects by project/module
-   Defects by release
-   Defects by category
-   Reopen rate
-   Regression rate
-   Average time to fix
-   Average time to verify
-   Frequently unstable modules
-   Common root causes
-   Requirement-related issues
-   Validation-error trends
-   Escaped production defects
-   Feedback-to-defect ratio

AI can then identify patterns such as:

> "Validation defects account for a disproportionate share of reopened
> issues in the procurement module."

or:

> "Several recent reports appear related to the same permissions
> behaviour."

These insights should be grounded in structured historical QA data
rather than guesses.

------------------------------------------------------------------------

# 22. Long-Term Product Loop

``` text
CAPTURE
   ↓
Show what happened
   ↓
STRUCTURE
   ↓
Turn natural evidence into useful reports
   ↓
CLASSIFY
   ↓
Separate defects from other feedback
   ↓
TRIAGE
   ↓
Prioritize and assign
   ↓
RESOLVE
   ↓
Developer fixes and provides evidence
   ↓
VERIFY
   ↓
QA confirms the actual outcome
   ↓
LEARN
   ↓
Use QA history to build better products
```

------------------------------------------------------------------------

# 23. Core Product Principles

## 1. Do not make users enter information the system already knows

Capture metadata automatically whenever practical.

## 2. Capture first, structure afterward

Do not interrupt testing with long forms.

## 3. One testing session can contain many issues

Testers should be able to mark a problem and continue.

## 4. Evidence should be contextual

A screenshot without the actions leading to it is often insufficient.

## 5. Feedback is not automatically a defect

Application quality should be measured using meaningful classifications.

## 6. Developer completion requires verification

"Fixed" and "verified" are separate states.

## 7. AI reduces work; it does not replace judgment

AI suggests, structures, summarizes, and detects missing context. Humans
make consequential QA decisions.

## 8. Store useful evidence, not unnecessary footage

Long sessions should not automatically become long-term cloud video
storage.

## 9. The workflow must remain faster than the behaviour it replaces

If reporting in QA Capture becomes more tedious than dropping a
screenshot in Teams, the product has failed regardless of how
sophisticated its features are.

------------------------------------------------------------------------

# 24. MVP Success Criteria

The first internal rollout should answer these questions:

1.  Can testers report issues faster than they currently can in Teams?
2.  Do developers receive enough context without repeatedly asking
    testers questions?
3.  Can one testing session comfortably produce many separate reports?
4.  Does AI-generated structuring reduce tester/PM documentation work?
5.  Are defects being separated accurately from suggestions and
    improvements?
6.  Can PMs clearly see which assigned issues have actually reached
    verification?
7.  Does fix evidence reduce unnecessary retesting and developer/PM
    back-and-forth?
8.  Is the recording/storage model reliable during realistic long
    testing sessions?

If the answer to these questions is yes, the MVP has validated the core
product and the larger QA intelligence platform is worth expanding.
