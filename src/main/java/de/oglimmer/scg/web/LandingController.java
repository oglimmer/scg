package de.oglimmer.scg.web;

import java.util.Locale;
import java.util.stream.IntStream;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.server.ResponseStatusException;

import de.oglimmer.scg.core.Card;
import de.oglimmer.scg.core.CardStack;
import lombok.RequiredArgsConstructor;

@Controller
@RequiredArgsConstructor
public class LandingController {

	private final ObjectProvider<BuildProperties> buildProperties;

	@GetMapping("/")
	public String landing(Model model, Locale locale) {
		model.addAttribute("cards", IntStream.rangeClosed(1, 8).mapToObj(Card::get).toList());
		// {0}..{7} in the page texts are the names of card 1..8, which come from the theme
		Object[] names = IntStream.rangeClosed(1, 8).mapToObj(no -> Card.get(no).getName()).toArray();
		model.addAttribute("n", names);
		model.addAttribute("cardCounts", CardStack.NUMBER_OF_CARDS);
		model.addAttribute("lang", "de".equals(locale.getLanguage()) ? "de" : "en");
		BuildProperties build = buildProperties.getIfAvailable();
		model.addAttribute("version", build != null ? "V" + build.getVersion() : "");
		return "landing";
	}

	@GetMapping(value = "/cards/{no}.png", produces = MediaType.IMAGE_PNG_VALUE)
	@ResponseBody
	public byte[] card(@PathVariable int no) {
		if (no < 1 || no > CardStack.NUMBER_OF_CARDS.length) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND);
		}
		return CardRenderer.png(Card.get(no));
	}

}
