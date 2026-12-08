package com.dmnkels.vacationplanner.common.preview;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LinkPreviewPageTest {

    @Test
    void maskiertTitelUndBeschreibungUndSetztDasBildMitVollerAdresse() {
        String html = LinkPreviewPage.page("Japan <2027> \"Tokio\"", "Du bist & 'eingeladen'", "https://vp.example.org:8443");

        assertThat(html).contains("<meta property=\"og:title\" content=\"Japan &lt;2027&gt; &quot;Tokio&quot;\" />");
        assertThat(html).contains("content=\"Du bist &amp; &#39;eingeladen&#39;\"");
        assertThat(html).contains("content=\"https://vp.example.org:8443/og-image.png\"");
        assertThat(html).doesNotContain("<2027>");
    }

    @Test
    void adresseNurMitPassendemHostUndOhneStandardport() {
        assertThat(LinkPreviewPage.origin("https", "evil.org\"><script>")).isEmpty();
        assertThat(LinkPreviewPage.origin(null, null)).isEmpty();
        assertThat(LinkPreviewPage.origin("http", "192.168.1.35:8095")).isEqualTo("http://192.168.1.35:8095");
        assertThat(LinkPreviewPage.originOf("https", "vp.example.org", 443)).isEqualTo("https://vp.example.org");
        assertThat(LinkPreviewPage.originOf("https", "vp.example.org", 8443)).isEqualTo("https://vp.example.org:8443");
    }
}
