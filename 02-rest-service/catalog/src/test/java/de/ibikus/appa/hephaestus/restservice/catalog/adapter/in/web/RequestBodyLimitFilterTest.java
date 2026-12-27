package de.ibikus.appa.hephaestus.restservice.catalog.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.util.unit.DataSize;
import org.springframework.web.server.ResponseStatusException;

/** The ways to read a body that Jackson does not take, so {@link RequestBodyLimitIT} cannot reach them. */
class RequestBodyLimitFilterTest {

    private static final int LIMIT = 8;

    @Test
    void readingByteByByteIsLimitedToo() throws Exception {
        var body = limited(withoutLength("123456789")).getInputStream();

        for (int i = 0; i < LIMIT; i++) {
            assertThat(body.read()).isEqualTo('1' + i);
        }
        assertThatThrownBy(body::read).satisfies(RequestBodyLimitFilterTest::isTooLarge);
    }

    @Test
    void theEndOfTheBodyIsNotCounted() throws Exception {
        var body = limited(withoutLength("12345678")).getInputStream();

        assertThat(body.readAllBytes()).hasSize(LIMIT);
        assertThat(body.read()).isEqualTo(-1);
        assertThat(body.isFinished()).isTrue();
    }

    @Test
    void theReaderIsLimitedToo() throws Exception {
        var reader = limited(withoutLength("123456789")).getReader();

        assertThatThrownBy(reader::readLine).satisfies(RequestBodyLimitFilterTest::isTooLarge);
    }

    @Test
    void theReaderKeepsTheEncodingOfTheRequest() throws Exception {
        var latin1 = new MockHttpServletRequest();
        latin1.setCharacterEncoding("ISO-8859-1");
        latin1.setContent("Gr\u00f6\u00dfe".getBytes(StandardCharsets.ISO_8859_1));
        var unknown = new MockHttpServletRequest();
        unknown.setContent("\u041c\u0435\u0447".getBytes(StandardCharsets.UTF_8));

        assertThat(limited(latin1).getReader().readLine()).isEqualTo("Gr\u00f6\u00dfe");
        assertThat(limited(unknown).getReader().readLine()).isEqualTo("\u041c\u0435\u0447");
    }

    /** Who asks twice goes on reading, and does not start counting from zero. */
    @Test
    void theStreamIsTheSameForEveryCaller() throws Exception {
        var request = limited(withoutLength("1234"));

        assertThat(request.getInputStream()).isSameAs(request.getInputStream());
    }

    @Test
    void whatIsNotReadingGoesToTheOriginalStream() throws Exception {
        var source = mock(ServletInputStream.class);
        when(source.available()).thenReturn(3);
        when(source.isReady()).thenReturn(true);
        var request = new MockHttpServletRequest() {
            @Override
            public ServletInputStream getInputStream() {
                return source;
            }
        };
        var body = limited(request).getInputStream();
        var listener = mock(ReadListener.class);

        body.setReadListener(listener);
        body.close();

        assertThat(body.available()).isEqualTo(3);
        assertThat(body.isReady()).isTrue();
        verify(source).setReadListener(listener);
        verify(source).close();
    }

    /** The request as the controller sees it behind the filter. */
    private static HttpServletRequest limited(HttpServletRequest request) throws Exception {
        var chain = new MockFilterChain();
        new RequestBodyLimitFilter(DataSize.ofBytes(LIMIT)).doFilter(request, new MockHttpServletResponse(), chain);
        return (HttpServletRequest) chain.getRequest();
    }

    /** A chunked body: nothing announces its size. */
    private static MockHttpServletRequest withoutLength(String body) {
        var request = new MockHttpServletRequest() {
            @Override
            public long getContentLengthLong() {
                return -1;
            }
        };
        request.setContent(body.getBytes(StandardCharsets.UTF_8));
        return request;
    }

    private static void isTooLarge(Throwable thrown) {
        assertThat(thrown)
                .isInstanceOfSatisfying(
                        ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONTENT_TOO_LARGE));
    }
}
