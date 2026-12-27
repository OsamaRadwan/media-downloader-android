package com.codex.mediadownloader;

import java.io.StringReader;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;

/** Shared bounded DASH reader. Each public player supplies its own media-address policy. */
final class InstagramDashManifest {
    static final class Rendition {
        final String videoUrl;
        final String audioUrl;
        final int width;
        final int height;
        final int bitrate;

        Rendition(String videoUrl, String audioUrl, int width, int height, int bitrate) {
            this.videoUrl = videoUrl;
            this.audioUrl = audioUrl;
            this.width = width;
            this.height = height;
            this.bitrate = bitrate;
        }
    }

    private InstagramDashManifest() { }

    static List<Rendition> parse(String xml) { return parse(xml, false); }

    static List<Rendition> parse(String xml, boolean sourceSilent) {
        return parse(xml, sourceSilent, url -> url);
    }

    interface Address { String resolve(String baseUrl); }

    static List<Rendition> parse(String xml, boolean sourceSilent, Address address) {
        if (xml == null || xml.length() < 20 || xml.length() > 1_000_000) return Collections.emptyList();
        // Android's parser does not support the disallow-doctype-decl feature.
        // Reject markup declarations before parsing so it cannot see a DTD or entity.
        if (xml.contains("<!")) return Collections.emptyList();
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            optionalFeature(factory, "http://apache.org/xml/features/disallow-doctype-decl", true);
            optionalFeature(factory, "http://xml.org/sax/features/external-general-entities", false);
            optionalFeature(factory, "http://xml.org/sax/features/external-parameter-entities", false);
            optionalFeature(factory, XMLConstants.FEATURE_SECURE_PROCESSING, true);
            try { factory.setXIncludeAware(false); } catch (UnsupportedOperationException ignored) { }
            factory.setExpandEntityReferences(false);
            DocumentBuilder builder = factory.newDocumentBuilder();
            builder.setErrorHandler(new DefaultHandler() {
                @Override public void error(SAXParseException error) throws SAXException { throw error; }
                @Override public void fatalError(SAXParseException error) throws SAXException { throw error; }
            });
            Document document = builder.parse(new InputSource(new StringReader(xml)));
            if (!"MPD".equals(document.getDocumentElement().getLocalName())) return Collections.emptyList();
            // This transfer path saves one complete video and audio pair. Never
            // combine streams from different periods or a separate inserted clip.
            if (document.getElementsByTagNameNS("*", "Period").getLength() > 1)
                return Collections.emptyList();
            NodeList adaptations = document.getElementsByTagNameNS("*", "AdaptationSet");
            if (adaptations.getLength() > 16) return Collections.emptyList();
            String audio = "";
            int audioBitrate = -1;
            boolean declaresAudio = false;
            List<Rendition> videos = new ArrayList<>();
            for (int i = 0; i < adaptations.getLength(); i++) {
                Element adaptation = (Element) adaptations.item(i);
                String kind = adaptation.getAttribute("contentType");
                if (kind.isEmpty()) kind = adaptation.getAttribute("mimeType").split("/", 2)[0];
                if ("audio".equals(kind)) declaresAudio = true;
                NodeList representations = adaptation.getElementsByTagNameNS("*", "Representation");
                if (representations.getLength() > 32) return Collections.emptyList();
                for (int j = 0; j < representations.getLength(); j++) {
                    Element representation = (Element) representations.item(j);
                    String url = address.resolve(baseUrl(representation));
                    if (!https(url)) continue;
                    int bandwidth = positive(representation.getAttribute("bandwidth"), Integer.MAX_VALUE);
                    if ("audio".equals(kind)) {
                        if (bandwidth >= audioBitrate) {
                            audio = url;
                            audioBitrate = bandwidth;
                        }
                    } else if ("video".equals(kind)) {
                        int width = positive(representation.getAttribute("width"), 8192);
                        int height = positive(representation.getAttribute("height"), 8192);
                        if (width > 0 && height > 0)
                            videos.add(new Rendition(url, "", width, height, bandwidth));
                    }
                }
            }
            if (audio.isEmpty() && (!sourceSilent || declaresAudio)) return Collections.emptyList();
            List<Rendition> paired = new ArrayList<>();
            for (Rendition video : videos)
                paired.add(new Rendition(video.videoUrl, audio, video.width, video.height, video.bitrate));
            paired.sort((a, b) -> {
                int size = Long.compare((long) b.width * b.height, (long) a.width * a.height);
                return size != 0 ? size : Integer.compare(b.bitrate, a.bitrate);
            });
            return paired.size() <= 16 ? paired : new ArrayList<>(paired.subList(0, 16));
        } catch (Exception invalid) {
            return Collections.emptyList();
        }
    }

    private static void optionalFeature(DocumentBuilderFactory factory, String name, boolean enabled) {
        try { factory.setFeature(name, enabled); }
        catch (ParserConfigurationException ignored) { }
    }

    private static String baseUrl(Element representation) {
        for (Node node = representation.getFirstChild(); node != null; node = node.getNextSibling())
            if (node instanceof Element && "BaseURL".equals(((Element) node).getLocalName()))
                return node.getTextContent().trim();
        return "";
    }

    private static int positive(String raw, int maximum) {
        try {
            int number = Integer.parseInt(raw);
            return number > 0 && number <= maximum ? number : 0;
        } catch (NumberFormatException invalid) {
            return 0;
        }
    }

    private static boolean https(String raw) {
        try {
            URI uri = new URI(raw);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null &&
                uri.getRawUserInfo() == null && uri.getRawFragment() == null;
        } catch (Exception invalid) {
            return false;
        }
    }
}
