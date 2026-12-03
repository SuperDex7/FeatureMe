// The Create tab opens /create-post as a modal (see TabBar); this screen is never shown.
import { Redirect } from 'expo-router';

export default function CreateTab() {
  return <Redirect href="/create-post" />;
}
