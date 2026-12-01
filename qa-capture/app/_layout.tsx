import { Stack } from "expo-router";

export default function RootLayout() {
  return (
    <Stack>
      <Stack.Screen name="index" options={{ title: "QA Capture" }} />
      <Stack.Screen name="capture/index" options={{ title: "Capture POC" }} />
    </Stack>
  );
}
