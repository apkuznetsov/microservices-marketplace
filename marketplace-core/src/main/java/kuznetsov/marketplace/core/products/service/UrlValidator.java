package kuznetsov.marketplace.core.products.service;

import java.net.URI;
import java.net.URISyntaxException;

final class UrlValidator {

    private UrlValidator() {
    }

    static boolean isValid(String stringUrl) {
        if (stringUrl == null || stringUrl.isBlank()) {
            return false;
        }
        try {
            URI uri = new URI(stringUrl);
            return uri.isAbsolute();
        } catch (URISyntaxException e) {
            return false;
        }
    }

}
