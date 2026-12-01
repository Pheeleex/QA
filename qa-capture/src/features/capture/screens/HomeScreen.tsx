import { Link } from "expo-router";
import { Pressable, StyleSheet, Text, View } from "react-native";

export function HomeScreen() {
  return (
    <View style={styles.container}>
      <View style={styles.header}>
        <Text style={styles.eyebrow}>Milestone 1</Text>
        <Text style={styles.title}>Capture proof of concept</Text>
        <Text style={styles.body}>
          Start an Android screen recording, leave the app, mark issue moments,
          then stop and keep the captured media path.
        </Text>
      </View>

      <Link href="/capture" asChild>
        <Pressable style={styles.primaryButton}>
          <Text style={styles.primaryButtonText}>Open capture</Text>
        </Pressable>
      </Link>
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
    justifyContent: "space-between",
    padding: 24,
    backgroundColor: "#F7F7F2",
  },
  header: {
    gap: 14,
    marginTop: 72,
  },
  eyebrow: {
    color: "#326273",
    fontSize: 13,
    fontWeight: "700",
    textTransform: "uppercase",
  },
  title: {
    color: "#1F2933",
    fontSize: 34,
    fontWeight: "800",
    lineHeight: 40,
  },
  body: {
    color: "#52616B",
    fontSize: 17,
    lineHeight: 25,
  },
  primaryButton: {
    alignItems: "center",
    justifyContent: "center",
    minHeight: 56,
    borderRadius: 8,
    backgroundColor: "#326273",
  },
  primaryButtonText: {
    color: "#FFFFFF",
    fontSize: 17,
    fontWeight: "700",
  },
});
