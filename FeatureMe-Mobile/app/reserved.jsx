// After signing up before launch: their name is saved, with the countdown
import React from 'react';
import { Redirect, useLocalSearchParams } from 'expo-router';
import LaunchCountdown from '../components/LaunchCountdown';
import { useLaunch } from '../services/launch';

export default function Reserved() {
  const { name } = useLocalSearchParams();
  const launch = useLaunch();
  if (launch.status !== 'closed') return <Redirect href="/login" />;
  return <LaunchCountdown launchAt={launch.launchAt} offset={launch.offset} reservedName={typeof name === 'string' ? name : ''} />;
}
