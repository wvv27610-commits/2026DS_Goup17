package com.example.dsfinal.crawler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;

import org.junit.jupiter.api.Test;

import com.example.dsfinal.crawler.UrlChecker.Status;

class UrlCheckerTest {

    @Test
    void classifiesHttpStatus() {
        assertEquals(Status.OK, UrlChecker.classify(200));
        assertEquals(Status.NOT_FOUND, UrlChecker.classify(404));
        assertEquals(Status.NOT_FOUND, UrlChecker.classify(410));
        assertEquals(Status.BLOCKED, UrlChecker.classify(403));
        assertEquals(Status.BLOCKED, UrlChecker.classify(429));
        assertEquals(Status.ERROR, UrlChecker.classify(500));
    }

    @Test
    void classifiesConnectionErrors() {
        assertEquals(Status.NO_DOMAIN, UrlChecker.classify(new UnknownHostException("no-such-dog-site.example")));
        assertEquals(Status.TIMEOUT, UrlChecker.classify(new SocketTimeoutException("Read timed out")));
        assertEquals(Status.TIMEOUT, UrlChecker.classify(new IOException("wrapped", new SocketTimeoutException())));
        assertEquals(Status.NOT_FOUND, UrlChecker.classify(new java.net.MalformedURLException("no protocol")));
        assertEquals(Status.ERROR, UrlChecker.classify(new IllegalArgumentException("something else")));
        assertTrue(UrlChecker.isWrongUrl(Status.NOT_FOUND) && UrlChecker.isWrongUrl(Status.NO_DOMAIN));
        assertFalse(UrlChecker.isWrongUrl(Status.BLOCKED));
        assertEquals(Status.ERROR, UrlChecker.classify(new IOException("SSL handshake failed")));
    }

    @Test
    void checkNeverThrows() {
        UrlChecker checker = new UrlChecker() {
            @Override
            protected Result open(String url) throws Exception {
                throw new UnknownHostException(url);
            }
        };
        UrlChecker.Result r = checker.check("https://fake.example/");
        assertEquals(Status.NO_DOMAIN, r.status());
        assertEquals(0, r.httpStatus());
        assertTrue(r.page().isEmpty());
        assertEquals("no-domain", r.status().code());
    }

    @Test
    void htmlContentTypes() {
        assertTrue(UrlChecker.isHtml("text/html; charset=utf-8"));
        assertTrue(UrlChecker.isHtml("application/xhtml+xml"));
        assertTrue(UrlChecker.isHtml(null));
        assertFalse(UrlChecker.isHtml("application/pdf"));
    }
}
