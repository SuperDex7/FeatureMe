// One audio player for the whole app. The mini player and the full player read from here.
import React, { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react';
import { Platform } from 'react-native';
import { setAudioModeAsync, useAudioPlayer, useAudioPlayerStatus } from 'expo-audio';
import { addView } from '../services/content';

const AudioContext = createContext(null);

export function useAudio() {
  const value = useContext(AudioContext);
  if (!value) throw new Error('useAudio must be used inside AudioProvider');
  return value;
}

export function AudioProvider({ children }) {
  const player = useAudioPlayer(null, { updateInterval: 250 });
  const status = useAudioPlayerStatus(player);
  const [track, setTrack] = useState(null); // the post being played
  const [error, setError] = useState(null);
  const viewed = useRef(new Set());

  useEffect(() => {
    setAudioModeAsync({
      playsInSilentMode: true,
      shouldPlayInBackground: true,
      shouldRouteThroughEarpiece: false,
      interruptionMode: 'doNotMix', // pause other apps' music, as music apps do
      allowsRecording: false,
    }).catch(() => {});
  }, []);

  // Back to the start when a track ends, so Play starts it again
  useEffect(() => {
    if (status.didJustFinish) {
      player.pause();
      Promise.resolve(player.seekTo(0)).catch(() => {});
    }
  }, [status.didJustFinish, player]);

  const lockScreen = useCallback((post) => {
    if (Platform.OS !== 'ios') return; // Android needs a native config change first
    try {
      player.setActiveForLockScreen(true, {
        title: post.title,
        artist: post.author?.userName,
        // The artist's banner, as on the track's artwork in the app
        artworkUrl: /^https?:\/\//i.test(post.author?.banner || '') ? post.author.banner : undefined,
      }, { showSeekForward: true, showSeekBackward: true });
    } catch {
      // Lock screen controls are a nice-to-have
    }
  }, [player]);

  /** Play a post, or pause/resume it if it's already loaded */
  const play = useCallback((post) => {
    if (!post?.music) {
      setError("This track can't be played.");
      return;
    }
    setError(null);
    if (track?.id === post.id) {
      if (status.playing) player.pause();
      else player.play();
      return;
    }
    player.replace({ uri: post.music });
    player.play();
    setTrack(post);
    lockScreen(post);
    if (!post.noView && !viewed.current.has(post.id)) {
      viewed.current.add(post.id);
      addView(post.id);
    }
  }, [track, status.playing, player, lockScreen]);

  const toggle = useCallback(() => {
    if (!track) return;
    if (status.playing) player.pause();
    else player.play();
  }, [track, status.playing, player]);

  const seek = useCallback((seconds) => {
    const max = status.duration || 0;
    player.seekTo(Math.max(0, Math.min(max, seconds)));
  }, [player, status.duration]);

  const skip = useCallback((delta) => seek((status.currentTime || 0) + delta), [seek, status.currentTime]);

  const stop = useCallback(() => {
    player.pause();
    try { player.setActiveForLockScreen(false); } catch { /* not active */ }
    setTrack(null);
  }, [player]);

  const value = useMemo(() => ({
    track,
    playing: status.playing,
    buffering: Boolean(track) && (status.isBuffering || !status.isLoaded),
    position: status.currentTime || 0,
    duration: status.duration || 0,
    error,
    play,
    toggle,
    seek,
    skip,
    stop,
    isCurrent: (post) => Boolean(post && track && post.id === track.id),
  }), [track, status, error, play, toggle, seek, skip, stop]);

  return <AudioContext.Provider value={value}>{children}</AudioContext.Provider>;
}
