package dev.luminel.lightfiles;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** JSON read with the line each value starts on, so that a mistake in a pack's file is reported where it is. */
final class LinedJson {
    /** Where Gson's reader says it is, in its own description and its errors. */
    private static final Pattern LINE = Pattern.compile(" at line (\\d+) column");
    /** How deep objects and arrays may nest: far deeper than a light file needs, too shallow to overflow the stack. */
    static final int MOST_NESTED = 16;

    private LinedJson() {
    }

    /**
     * A value and the line it starts on: an object as a {@code Map<String, Node>} in the order written, an array as a
     * {@code List<Node>}, a string, a number as a {@code Double}, a {@code Boolean}, or null.
     */
    record Node(int line, Object value) {
        /** The object's members, or null where the value is no object. */
        @SuppressWarnings("unchecked")
        Map<String, Node> members() {
            return value instanceof Map ? (Map<String, Node>) value : null;
        }

        /** The array's values, or null where the value is no array. */
        @SuppressWarnings("unchecked")
        List<Node> values() {
            return value instanceof List ? (List<Node>) value : null;
        }
    }

    /** JSON that could not be read, and the line it went wrong on. */
    static final class Malformed extends Exception {
        private static final long serialVersionUID = 1L;
        final int line;

        Malformed(int line, String message) {
            super(message);
            this.line = line;
        }
    }

    /** Reads one JSON value, strictly, telling {@code problems} of a key written twice in an object. */
    static Node read(Reader in, LightFile.Problems problems) throws Malformed {
        JsonReader reader = new JsonReader(in);
        try {
            Node read = value(reader, 0, problems);
            if (reader.peek() != JsonToken.END_DOCUMENT) {
                throw new Malformed(line(reader.toString()), "something follows the file's one value");
            }
            return read;
        } catch (IOException | IllegalStateException | NumberFormatException failure) {
            String said = String.valueOf(failure.getMessage());
            Matcher where = LINE.matcher(said);
            String what = where.find() ? said.substring(0, where.start()) : said;
            throw new Malformed(Math.max(line(said), line(reader.toString())), "not JSON: " + what);
        }
    }

    /** A value within {@code depth} objects and arrays. */
    private static Node value(JsonReader reader, int depth, LightFile.Problems problems) throws IOException, Malformed {
        JsonToken token = reader.peek();
        int line = line(reader.toString());
        if (depth == MOST_NESTED && (token == JsonToken.BEGIN_OBJECT || token == JsonToken.BEGIN_ARRAY)) {
            throw new Malformed(line, "objects and arrays nest more than " + MOST_NESTED + " deep");
        }
        return switch (token) {
            case BEGIN_OBJECT -> new Node(line, members(reader, depth + 1, problems));
            case BEGIN_ARRAY -> new Node(line, values(reader, depth + 1, problems));
            case STRING -> new Node(line, reader.nextString());
            case NUMBER -> new Node(line, reader.nextDouble());
            case BOOLEAN -> new Node(line, reader.nextBoolean());
            case NULL -> nothing(reader, line);
            default -> throw new IOException("a value was expected" + reader);
        };
    }

    private static Map<String, Node> members(JsonReader reader, int depth, LightFile.Problems problems)
        throws IOException, Malformed {
        Map<String, Node> members = new LinkedHashMap<>();
        reader.beginObject();
        while (reader.hasNext()) {
            String key = reader.nextName();
            Node value = value(reader, depth, problems);
            if (members.put(key, value) != null) {
                problems.at(value.line(), "\"" + key + "\" is written twice in one object; the last is read");
            }
        }
        reader.endObject();
        return members;
    }

    private static List<Node> values(JsonReader reader, int depth, LightFile.Problems problems)
        throws IOException, Malformed {
        List<Node> values = new ArrayList<>();
        reader.beginArray();
        while (reader.hasNext()) {
            values.add(value(reader, depth, problems));
        }
        reader.endArray();
        return values;
    }

    private static Node nothing(JsonReader reader, int line) throws IOException {
        reader.nextNull();
        return new Node(line, null);
    }

    /** The line a description of Gson's names, or 0 where it names none. */
    private static int line(String described) {
        Matcher where = LINE.matcher(described);
        return where.find() ? Integer.parseInt(where.group(1)) : 0;
    }
}
