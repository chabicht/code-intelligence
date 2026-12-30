package com.chabicht.codeintelligence.preferences;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.regex.Pattern;

import org.eclipse.core.runtime.Platform;
import org.junit.jupiter.api.Test;

import com.chabicht.code_intelligence.Activator;

class ModelDefinitionsHelpTest {
	@Test
	void registersContextHelp() {
		var contexts = Platform.getExtensionRegistry().getConfigurationElementsFor("org.eclipse.help.contexts");
		assertTrue(Arrays.stream(contexts).anyMatch(element ->
				Activator.PLUGIN_ID.equals(element.getContributor().getName())
				&& "help/contexts.xml".equals(element.getAttribute("file"))));
	}

	@Test
	void bundledGuidesMatchMarkdown() throws IOException {
		for (var page : GenerateHelp.pages().entrySet()) {
			assertEquals(page.getValue(), bundled("help/" + page.getKey()), "Run GenerateHelp to refresh Eclipse help");
		}
	}

	@Test
	void localLinksAndScreenshotsResolve() throws IOException {
		String contexts = bundled("help/contexts.xml");
		assertTrue(contexts.contains("id=\"model_definitions\""));
		checkLinks(contexts, "", "");
		for (String page : GenerateHelp.pages().keySet()) {
			checkLinks(bundled("help/" + page), "help/", page);
		}
	}

	private void checkLinks(String source, String base, String current) throws IOException {
		var links = Pattern.compile("(?:href|src)=\"([^\"]+)\"").matcher(source);
		while (links.find()) {
			String link = links.group(1);
			if (link.startsWith("https://") || link.startsWith("http://")) continue;
			String[] parts = link.split("#", 2);
			String path = base + (parts[0].isEmpty() ? current : parts[0]);
			assertNotNull(Activator.class.getResource("/" + path), link);
			if (parts.length == 2) {
				assertTrue(bundled(path).contains("id=\"" + parts[1] + "\""), link);
			}
		}
	}

	private String bundled(String path) throws IOException {
		try (var stream = Activator.class.getResourceAsStream("/" + path)) {
			assertNotNull(stream, path);
			return new String(stream.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
		}
	}
}
