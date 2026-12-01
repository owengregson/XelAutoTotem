package me.vexmc.xelautototem.kernel;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Asks GitHub, once per launch, for the newest released version.
 *
 * The request runs on the HTTP client's own threads and never blocks the
 * game. Any failure (offline, rate limited, nothing released yet) is silent
 * apart from one log line: an update notice is a courtesy, not a feature the
 * game should ever wait on or complain about.
 */
public final class UpdateCheck {
	private static final String LATEST = "https://api.github.com/repos/owengregson/XelAutoTotem/releases/latest";
	public static final String RELEASES_PAGE = "https://github.com/owengregson/XelAutoTotem/releases/latest";
	private static final Pattern TAG = Pattern.compile("\"tag_name\"\\s*:\\s*\"([^\"]+)\"");

	private final String current;
	private volatile String newer;

	public UpdateCheck(String currentVersion) {
		this.current = currentVersion;
	}

	/** The newer version that exists, or null when there is none or the check has not finished. */
	public String newerVersion() {
		return newer;
	}

	public void start(Consumer<String> log) {
		try {
			HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
			HttpRequest request = HttpRequest.newBuilder(URI.create(LATEST))
					.timeout(Duration.ofSeconds(8))
					.header("User-Agent", "XelAutoTotem")
					.header("Accept", "application/vnd.github+json")
					.GET()
					.build();
			client.sendAsync(request, HttpResponse.BodyHandlers.ofString()).whenComplete((response, error) -> {
				if (error != null) {
					log.accept("update check failed: " + error);
					return;
				}
				if (response.statusCode() == 404) {
					// The repository has no published release yet. Nothing to compare with.
					return;
				}
				if (response.statusCode() != 200) {
					log.accept("update check: GitHub answered " + response.statusCode());
					return;
				}
				Matcher matcher = TAG.matcher(response.body());
				if (matcher.find() && isNewer(matcher.group(1), current)) {
					newer = matcher.group(1);
					log.accept("update available: " + newer + " (running " + current + ")");
				}
			});
		} catch (RuntimeException e) {
			log.accept("update check could not start: " + e);
		}
	}

	/**
	 * Compares two version strings number by number. Leading letters ("v2.0.1")
	 * and anything from the first '+' or '-' on ("2.0.0+mc1.21") are ignored.
	 */
	static boolean isNewer(String candidate, String than) {
		int[] a = numbers(candidate);
		int[] b = numbers(than);
		for (int i = 0; i < Math.max(a.length, b.length); i++) {
			int left = i < a.length ? a[i] : 0;
			int right = i < b.length ? b[i] : 0;
			if (left != right) {
				return left > right;
			}
		}
		return false;
	}

	private static int[] numbers(String version) {
		String core = version.replaceFirst("^[^0-9]*", "").split("[+-]", 2)[0];
		String[] parts = core.split("\\.");
		int[] out = new int[parts.length];
		for (int i = 0; i < parts.length; i++) {
			try {
				out[i] = Integer.parseInt(parts[i].replaceAll("[^0-9].*$", ""));
			} catch (NumberFormatException e) {
				out[i] = 0;
			}
		}
		return out;
	}
}
