# App Routes

Expo Router uses this directory for file-based routes. Keep files here thin:
route files should compose layouts, set route options, and delegate screen
implementation to `src/features`.

Example:

```tsx
export { CaptureScreen as default } from "@/features/capture/screens/CaptureScreen";
```
