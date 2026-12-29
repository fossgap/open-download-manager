package org.odm.gtk4;

import java.net.URI;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Predicate;
import org.gnome.gdk.Clipboard;
import org.gnome.gio.Cancellable;
import org.gnome.gtk.Entry;
import org.gnome.gtk.Window;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.manager.url.DownloadUrlPolicy;

/** Reads the desktop clipboard for manual URL entry and batch imports. */
final class ClipboardUrlPrefill {

    private static final Logger LOGGER = LoggerFactory.getLogger(ClipboardUrlPrefill.class);

    private ClipboardUrlPrefill() {
    }

    /**
     * Reads the GTK session clipboard without blocking the main loop and
     * inserts the first URL accepted by the dialog's input policy. Existing
     * text is never replaced.
     */
    static void populate(Window owner, Entry entry, Predicate<URI> accepts) {
        if (owner == null || entry == null || accepts == null
                || !entry.getText().isBlank()) {
            return;
        }
        readText(owner).thenAccept(content -> {
            if (owner.getVisible() && entry.getText().isBlank()) {
                firstMatchingUrl(content, accepts).ifPresent(uri -> entry.setText(uri.toString()));
            }
        }).exceptionally(failure -> {
            LOGGER.debug("Could not prefill URL from clipboard", failure);
            return null;
        });
    }

    /** Start on the GTK thread. Successful reads complete there, independently of monitoring. */
    static CompletableFuture<String> readText(Window owner) {
        try {
            Clipboard clipboard = owner.getClipboard();
            var text = new CompletableFuture<String>();
            var cancellation = new Cancellable();
            clipboard.readTextAsync(cancellation, result -> {
                try {
                    text.complete(clipboard.readTextFinish(result));
                } catch (Exception failure) {
                    text.completeExceptionally(failure);
                }
            });
            // An external clipboard owner can advertise text and never send it.
            return text.orTimeout(10, TimeUnit.SECONDS).whenComplete((content, error) -> {
                if (error instanceof TimeoutException) {
                    UiThread.marshal(cancellation::cancel);
                }
            });
        } catch (Exception failure) {
            return CompletableFuture.failedFuture(failure);
        }
    }

    static Optional<URI> firstMatchingUrl(String clipboardContent,
            Predicate<URI> accepts) {
        if (accepts == null) {
            return Optional.empty();
        }
        return DownloadUrlPolicy.extract(clipboardContent).stream()
                .map(DownloadUrlPolicy.ValidatedSource::uri)
                .filter(accepts)
                .findFirst();
    }

    static boolean isWebPage(URI uri) {
        return uri != null && DownloadUrlPolicy.parse(uri.toString())
                .map(DownloadUrlPolicy.ValidatedSource::isWeb).orElse(false);
    }
}
