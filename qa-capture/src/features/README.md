# Features

Feature folders own code for a product area: screens, local components, hooks,
services, store, and feature-specific types.

Use this when code belongs primarily to one workflow. Promote code to
`src/shared` only after at least two features need it.

Current milestone:

- `capture` supports the Milestone 1 capture proof of concept.

Suggested shape:

```text
features/
  capture/
    screens/
    components/
    hooks/
    services/
    store/
    types.ts
```
