package de.oglimmer.scg.web;

import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import lombok.SneakyThrows;

public enum ScgProperties {
	INSTANCE;

	private static final String SYSTEM_PROPERTY = "scg.properties";
	private Properties prop = new Properties();

	@SneakyThrows(value = IOException.class)
	private ScgProperties() {
		if (isAbsoluteFilepathAvail()) {
			loadFromAbsoluteFilename();
		} else {
			loadFromClasspath();
		}
	}

	private boolean isAbsoluteFilepathAvail() {
		return getFilenameProperty() != null;
	}

	private String getFilenameProperty() {
		return System.getProperty(SYSTEM_PROPERTY);
	}

	private void loadFromClasspath() throws IOException {
		prop.load(this.getClass().getResourceAsStream("/scg.properties"));
	}

	private void loadFromAbsoluteFilename() throws IOException, FileNotFoundException {
		try (InputStream is = new FileInputStream(getFilenameProperty())) {
			prop.load(is);
		}
	}

	/** A setting from the env var (e.g. cards.dir -> CARDS_DIR), else from scg.properties. */
	private String get(String key, String defaultValue) {
		String env = System.getenv(key.toUpperCase().replace('.', '_'));
		return env != null && !env.isBlank() ? env : prop.getProperty(key, defaultValue);
	}

	public String getDiscordToken() {
		return get("discord.token", "");
	}

	/** Checkout of the private card set (scg-private), or empty for the generic cards */
	public String getCardsDir() {
		return get("cards.dir", "");
	}

	public String getBackupDir() {
		return get("backup.dir", null);
	}

	public String getRulesUrl() {
		return get("rules.url", "https://scg.oglimmer.com/");
	}

	public String getTheme() {
		return get("theme", null);
	}

	/** A file of the private card set (cards.dir), or null if there is none. */
	public Path cardFile(String pathInCardsDir) {
		if (getCardsDir().isBlank()) {
			return null;
		}
		Path path = Path.of(getCardsDir(), pathInCardsDir);
		return Files.exists(path) ? path : null;
	}

}
