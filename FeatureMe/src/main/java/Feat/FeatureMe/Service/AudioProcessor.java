package Feat.FeatureMe.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Makes the MP3s for a post that's for sale from the creator's master file,
 * using ffmpeg (installed in the Docker image; locally it must be on the PATH
 * or set with media.ffmpeg-path / media.ffprobe-path).
 *
 * Because the public preview is made from the same file buyers get, what
 * people hear is always what they buy.
 */
@Component
public class AudioProcessor {

    public static final int CLIP_SECONDS = 60;
    private static final long TIMEOUT_SECONDS = 180;

    private final String ffmpeg;
    private final String ffprobe;

    public AudioProcessor(@Value("${media.ffmpeg-path:ffmpeg}") String ffmpeg,
            @Value("${media.ffprobe-path:ffprobe}") String ffprobe) {
        this.ffmpeg = ffmpeg;
        this.ffprobe = ffprobe;
    }

    /** What's in an uploaded audio file */
    public record AudioInfo(String codec, double durationSeconds) {
        public boolean isPcm() { return codec != null && codec.startsWith("pcm_"); }
        public boolean isMp3() { return "mp3".equals(codec); }
    }

    /** Thrown when a file isn't usable audio, or ffmpeg isn't available */
    public static class AudioException extends Exception {
        public AudioException(String message) { super(message); }
    }

    /** Reads the first audio stream's codec and the file's length */
    public AudioInfo probe(Path file) throws AudioException {
        String out = run(List.of(ffprobe, "-v", "error", "-select_streams", "a:0",
            "-show_entries", "stream=codec_name:format=duration", "-of", "default=noprint_wrappers=1",
            file.toString()));
        String codec = null;
        double duration = 0;
        for (String line : out.split("\\R")) {
            if (line.startsWith("codec_name=")) codec = line.substring("codec_name=".length()).trim();
            if (line.startsWith("duration=")) {
                try {
                    duration = Double.parseDouble(line.substring("duration=".length()).trim());
                } catch (NumberFormatException ignored) {
                    // left at 0, rejected below
                }
            }
        }
        if (codec == null || duration <= 0) {
            throw new AudioException("That file doesn't look like audio.");
        }
        return new AudioInfo(codec, duration);
    }

    /**
     * Encodes an MP3. With clipSeconds > 0 only the start is kept, fading out
     * over the last few seconds.
     */
    public void toMp3(Path input, Path output, int kbps, int clipSeconds) throws AudioException {
        List<String> cmd = new ArrayList<>(List.of(ffmpeg, "-v", "error", "-nostdin", "-y", "-i", input.toString(),
            "-map", "0:a:0", "-vn", "-map_metadata", "-1", "-ac", "2", "-ar", "44100",
            "-codec:a", "libmp3lame", "-b:a", kbps + "k"));
        if (clipSeconds > 0) {
            int fade = Math.min(5, clipSeconds / 4);
            cmd.addAll(List.of("-t", Integer.toString(clipSeconds),
                "-af", "afade=t=out:st=" + (clipSeconds - fade) + ":d=" + fade));
        }
        cmd.add(output.toString());
        run(cmd);
    }

    private String run(List<String> cmd) throws AudioException {
        // Output goes to a file, so a stuck process can't block us reading its pipe past the timeout
        Path log;
        try {
            log = Files.createTempFile("ffmpeg-", ".log");
        } catch (IOException e) {
            throw new AudioException("Couldn't process the audio. Try again.");
        }
        Process process;
        try {
            process = new ProcessBuilder(cmd).redirectErrorStream(true).redirectOutput(log.toFile()).start();
        } catch (IOException e) {
            deleteQuietly(log);
            System.err.println("Audio: couldn't start " + cmd.get(0) + ": " + e.getMessage());
            throw new AudioException("Audio processing isn't available right now. Try again later.");
        }
        try {
            if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new AudioException("Processing the audio took too long. Try a smaller file.");
            }
            String text = Files.readString(log, StandardCharsets.UTF_8);
            if (process.exitValue() != 0) {
                System.err.println("Audio: " + cmd.get(0) + " failed: " + text.lines().limit(5).toList());
                throw new AudioException("That file doesn't look like audio we can read.");
            }
            return text;
        } catch (IOException e) {
            process.destroyForcibly();
            throw new AudioException("Couldn't read the audio file.");
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new AudioException("Processing the audio was interrupted.");
        } finally {
            deleteQuietly(log);
        }
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // temp file; the OS cleans it up eventually
        }
    }
}
