package com.fireframe.home;

import java.io.IOException;
import java.io.InputStream;

// The network, as the Fetcher and the city lookup use it. The app uses NetHttp; tests use canned answers.
interface Http {
    // The body of a 200 answer as text. Anything else throws.
    String read(String url) throws IOException;

    // The body of a 200 answer as a stream, for the caller to close. Anything else throws.
    InputStream open(String url) throws IOException;
}
