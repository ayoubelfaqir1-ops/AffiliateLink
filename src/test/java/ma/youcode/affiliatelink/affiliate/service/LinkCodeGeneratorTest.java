package ma.youcode.affiliatelink.affiliate.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Affiliate Module: LinkCodeGenerator Unit Tests")
class LinkCodeGeneratorTest {

    private final LinkCodeGenerator generator = new LinkCodeGenerator();

    @Test
    @DisplayName("R-05: generated code is exactly 10 base62 characters")
    void generatesTenBase62Characters() {
        String code = generator.generate();

        assertThat(code)
                .hasSize(LinkCodeGenerator.LENGTH)
                .matches("[0-9a-zA-Z]{10}");
    }

    @Test
    @DisplayName("R-05: 1,000 generated codes are all different")
    void generatesUniqueCodes() {
        Set<String> codes = new HashSet<>();

        for (int i = 0; i < 1_000; i++) {
            codes.add(generator.generate());
        }

        assertThat(codes).hasSize(1_000);
    }
}
