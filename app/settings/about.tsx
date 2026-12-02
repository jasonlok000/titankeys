import { Row, Screen, Stack, Text, openURL, useSnapshot } from "ink";
import { arrowOutward, chevronRight } from "ink/icons";
import { state } from "../../lib/titankeys";
import { PRIVACY_URL } from "../../lib/connected";
import { hasReleaseNotes, versionWithDate } from "../../lib/release-notes";
import { Note } from "../../lib/note";
import icon from "../../assets/icon.png";

export default function About() {
  const result = useSnapshot(state);
  return <Screen title="About">
    <Stack justify="space-between" align="stretch">
      <Stack gap="content">
        <Row image={icon} title="TitanKeys" subtitle={result.status === "ready" ? `Version ${versionWithDate(result.data.version)}` : undefined} />
        {result.status === "ready" && hasReleaseNotes(result.data.version)
          && <Row title="What's new" endIcon={chevronRight} href="/settings/whats-new" />}
        <Row title="Source code" endIcon={arrowOutward} onPress={() => void openURL("https://github.com/jasonlok000/titankeys")} />
        <Row title="Based on Atlas" subtitle="A modified version of Atlas by Julian Hall" endIcon={arrowOutward}
          onPress={() => void openURL("https://github.com/juleshall4/atlas")} />
        <Row title="Licences" endIcon={chevronRight} href="/settings/licences" />
        <Row title="Privacy policy" endIcon={arrowOutward} onPress={() => void openURL(PRIVACY_URL)} />
      </Stack>
      <Stack align="center" gap={4}>
        <Note align="center">Powered by</Note>
        <Text align="center">FUTO Swipe</Text>
      </Stack>
    </Stack>
  </Screen>;
}
