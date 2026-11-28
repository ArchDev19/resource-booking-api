package dev.portfolio.resourcebooking.shared.openapi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import dev.portfolio.resourcebooking.IntegrationTest;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Keeps the published contract ({@code docs/openapi.json}) in sync with the code. Any API change
 * (new field, renamed parameter, removed endpoint) fails this test until the file is regenerated,
 * so contract changes are always visible and reviewed in the pull request diff.
 *
 * <p>Regenerate with: {@code ./mvnw verify -Dit.test=OpenApiContractIT -Dopenapi.update=true}
 */
@IntegrationTest
class OpenApiContractIT {

  private static final Path CONTRACT = Path.of("docs/openapi.json");

  @Autowired MockMvc mockMvc;

  @Test
  void publishedContractMatchesTheCode() throws Exception {
    JsonMapper mapper = JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();
    String body =
        mockMvc.perform(get("/v3/api-docs")).andReturn().getResponse().getContentAsString();
    String generated = mapper.writeValueAsString(mapper.readTree(body)) + "\n";

    if (Boolean.getBoolean("openapi.update")) {
      Files.writeString(CONTRACT, generated, StandardCharsets.UTF_8);
    }

    assertThat(CONTRACT).exists();
    JsonNode expected = mapper.readTree(Files.readString(CONTRACT, StandardCharsets.UTF_8));
    assertThat(mapper.readTree(generated))
        .as(
            "docs/openapi.json is out of date. Regenerate it with:"
                + " ./mvnw verify -Dit.test=OpenApiContractIT -Dopenapi.update=true")
        .isEqualTo(expected);
  }
}
