package de.oglimmer.scg.web;

import org.springframework.stereotype.Component;

import de.oglimmer.scg.discord.DiscordListener;
import de.oglimmer.scg.discord.DiscordSender;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
public class ScgLifecycle {

	@PostConstruct
	public void start() throws InterruptedException {
		GameManager.INSTANCE.restoreSavedGames();
		String token = ScgProperties.INSTANCE.getDiscordToken();
		if (token.isBlank()) {
			log.warn("No Discord token (env DISCORD_TOKEN or discord.token). The Discord bot is off.");
			return;
		}
		DiscordSender.start(DiscordListener.connect(token));
	}

	@PreDestroy
	public void stop() {
		DiscordSender.close();
	}

}
