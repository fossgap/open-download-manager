"""Keep the first HTML5 player with matching formats and subtitles on each page."""
from yt_dlp.extractor.genericembeds import HTML5MediaEmbedIE


class _OdmHTML5MediaEmbedIE(HTML5MediaEmbedIE, plugin_name='odm'):
    def _extract_from_webpage(self, url, webpage):
        seen = {}
        # Filter after yt-dlp assigns IDs so existing archive entries and partial
        # files still refer to the same video when duplicates precede it.
        for entry in super()._extract_from_webpage(url, webpage):
            formats = entry.get('formats') or []
            urls = tuple(fmt.get('url') for fmt in formats)
            if urls and all(urls):
                # Players sharing URLs can still have different request headers or captions.
                variants = seen.setdefault(urls, [])
                tracks = (formats, entry.get('subtitles'))
                if tracks in variants:
                    continue
                variants.append(tracks)
            yield entry
