// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.critical;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.zip.CRC32;

/**
 * Java 8, dependency-free lossless JSON token codec. Strings retain their original escapes; numbers
 * retain their exact JSON lexeme; object and array encounter order are never changed.
 */
public final class CriticalJsonData {

    private static final int MAGIC = 0x47434a42, VERSION = 1;
    public static final int MAX_BYTES = 16 * 1024 * 1024;
    public static final int MAX_DEPTH = 128, MAX_NODES = 2000000, MAX_DICT = 65536;
    private static final Pattern NUMBER = Pattern.compile("-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?");
    private static final int NIL = 0, FALSE = 1, TRUE = 2, INTEGER = 3, NUMBER_REF = 4, STRING_REF = 5, ARRAY = 6,
        OBJECT = 7, ROWS = 8, RUNS = 9, INLINE_STRING = 10;

    private CriticalJsonData() {}

    /** Streaming visitor for direct binary decoding without intermediate JSON string expansion. */
    public interface Visitor {

        void visitNull() throws IOException;

        void visitBoolean(boolean value) throws IOException;

        void visitInt(int value) throws IOException;

        void visitNumber(String lexeme) throws IOException;

        void visitString(String unescaped) throws IOException;

        void beginArray(int count) throws IOException;

        void endArray() throws IOException;

        void beginObject(int count) throws IOException;

        void visitKey(String unescaped) throws IOException;

        void endObject() throws IOException;
    }

    public static byte[] compile(InputStream input) throws IOException {
        return compile(input, false);
    }

    /** Only prefab builds opt in. The ordinary model compiler keeps its original bytes. */
    public static byte[] compilePrefab(InputStream input) throws IOException {
        return compile(input, true);
    }

    private static byte[] compile(InputStream input, boolean prefab) throws IOException {
        byte[] original = bounded(input, MAX_BYTES);
        Parser parser = new Parser(utf8(original));
        Node root = parser.value(0);
        parser.ws();
        if (parser.at != parser.s.length()) throw bad("Trailing JSON data");
        LinkedHashMap<String, Integer> dictionary = new LinkedHashMap<>();
        collect(root, dictionary);
        // Keep rare literals next to their repeated context so ZIP can match whole records.
        if (prefab && root.kind == OBJECT) dictionary.entrySet()
            .removeIf(
                e -> e.getValue() < 3 && e.getKey()
                    .charAt(0) == '"');
        int index = 0;
        for (Map.Entry<String, Integer> e : dictionary.entrySet()) e.setValue(index++);
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        DataOutputStream body = new DataOutputStream(buffer);
        varint(body, dictionary.size());
        for (String token : dictionary.keySet()) writeToken(body, token);
        if (!prefab || !writeRuns(body, root)) write(body, root, dictionary);
        byte[] payload = buffer.toByteArray();
        if (payload.length > MAX_BYTES) throw bad("Compiled payload too large");
        StringBuilder json = new StringBuilder();
        render(root, json);
        int renderedBytes = json.toString()
            .getBytes(StandardCharsets.UTF_8).length;
        CRC32 crc = new CRC32();
        crc.update(payload);
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(result);
        out.writeInt(MAGIC);
        out.writeByte(VERSION);
        out.writeInt(payload.length);
        out.writeInt(renderedBytes);
        out.writeInt((int) crc.getValue());
        try {
            out.write(
                MessageDigest.getInstance("SHA-256")
                    .digest(original));
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
        out.write(payload);
        return result.toByteArray();
    }

    public static String read(InputStream input) throws IOException {
        CompiledPayload p = readHeaderAndDict(input);
        Decoder decoder = new Decoder(p.data, p.dict, p.dictUtf8Lengths, p.expanded, p.payloadLength);
        decoder.value(0, false);
        if (p.data.read() != -1) throw bad("Trailing token data");
        if (decoder.utf8Bytes != p.expanded) throw bad("Decoded length mismatch");
        return decoder.out.toString();
    }

    /** Decodes compiled binary JSON directly to a streaming visitor without expanding a full JSON string. */
    public static void decode(InputStream input, Visitor visitor) throws IOException {
        CompiledPayload p = readHeaderAndDict(input);
        VisitorDecoder decoder = new VisitorDecoder(p.data, p.dict, p.dictUtf8Lengths, p.expanded, visitor);
        decoder.value(0, false);
        if (p.data.read() != -1) throw bad("Trailing token data");
        if (decoder.utf8Bytes != p.expanded) throw bad("Decoded length mismatch");
    }

    private static final class CompiledPayload {

        final DataInputStream data;
        final String[] dict;
        final int[] dictUtf8Lengths;
        final int expanded;
        final int payloadLength;

        CompiledPayload(DataInputStream data, String[] dict, int[] dictUtf8Lengths, int expanded, int payloadLength) {
            this.data = data;
            this.dict = dict;
            this.dictUtf8Lengths = dictUtf8Lengths;
            this.expanded = expanded;
            this.payloadLength = payloadLength;
        }
    }

    private static CompiledPayload readHeaderAndDict(InputStream input) throws IOException {
        DataInputStream in = new DataInputStream(input);
        if (in.readInt() != MAGIC || in.readUnsignedByte() != VERSION) throw bad("Unsupported critical JSON format");
        int length = in.readInt(), expanded = in.readInt(), checksum = in.readInt();
        if (length < 1 || length > MAX_BYTES || expanded < 1 || expanded > MAX_BYTES)
            throw bad("Invalid payload limits");
        byte[] sha = new byte[32];
        in.readFully(sha);
        byte[] payload = new byte[length];
        in.readFully(payload);
        if (in.read() != -1) throw bad("Trailing compiled data");
        CRC32 crc = new CRC32();
        crc.update(payload);
        if ((int) crc.getValue() != checksum) throw bad("Critical JSON checksum mismatch");
        DataInputStream data = new DataInputStream(new ByteArrayInputStream(payload));
        int size = varint(data);
        if (size > MAX_DICT || size > length) throw bad("Dictionary limit");
        String[] dict = new String[size];
        int[] dictUtf8Lengths = new int[size];
        for (int i = 0; i < size; i++) {
            int bytes = varint(data);
            if (bytes < 1 || bytes > data.available()) throw bad("Dictionary token length");
            byte[] raw = new byte[bytes];
            data.readFully(raw);
            String token = utf8(raw);
            if (!isValidDictionaryToken(token)) throw bad("Invalid dictionary token");
            dict[i] = token;
            dictUtf8Lengths[i] = bytes;
        }
        return new CompiledPayload(data, dict, dictUtf8Lengths, expanded, length);
    }

    private static boolean isValidDictionaryToken(String token) {
        if (token.isEmpty()) return false;
        return token.charAt(0) == '"' ? isValidStringToken(token) : isValidNumber(token);
    }

    private static boolean isValidStringToken(String s) {
        int len = s.length();
        if (len < 2 || s.charAt(0) != '"') return false;
        int i = 1;
        while (i < len) {
            char ch = s.charAt(i++);
            if (ch == '"') return i == len;
            if (ch < 32) return false;
            if (ch == '\\') {
                if (i >= len) return false;
                char escape = s.charAt(i++);
                if (escape == 'u') {
                    if (i + 4 > len) return false;
                    for (int j = 0; j < 4; j++) if (!isAsciiHex(s.charAt(i++))) return false;
                } else if (escape != '"' && escape != '\\'
                    && escape != '/'
                    && escape != 'b'
                    && escape != 'f'
                    && escape != 'n'
                    && escape != 'r'
                    && escape != 't') {
                        return false;
                    }
            }
        }
        return false;
    }

    private static boolean isValidNumber(String s) {
        int len = s.length(), i = 0;
        if (i >= len) return false;
        if (s.charAt(i) == '-') {
            i++;
            if (i >= len) return false;
        }
        char c = s.charAt(i);
        if (c == '0') {
            i++;
        } else if (c >= '1' && c <= '9') {
            i++;
            while (i < len && s.charAt(i) >= '0' && s.charAt(i) <= '9') i++;
        } else {
            return false;
        }
        if (i < len && s.charAt(i) == '.') {
            i++;
            int digits = 0;
            while (i < len && s.charAt(i) >= '0' && s.charAt(i) <= '9') {
                i++;
                digits++;
            }
            if (digits == 0) return false;
        }
        if (i < len && (s.charAt(i) == 'e' || s.charAt(i) == 'E')) {
            i++;
            if (i < len && (s.charAt(i) == '+' || s.charAt(i) == '-')) i++;
            int digits = 0;
            while (i < len && s.charAt(i) >= '0' && s.charAt(i) <= '9') {
                i++;
                digits++;
            }
            if (digits == 0) return false;
        }
        return i == len;
    }

    private static boolean isAsciiHex(char c) {
        return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
    }

    private static int hexValue(char c) {
        if (c >= '0' && c <= '9') return c - '0';
        if (c >= 'a' && c <= 'f') return c - 'a' + 10;
        return c - 'A' + 10;
    }

    private static String unescapeString(String token) throws IOException {
        int len = token.length();
        if (token.indexOf('\\') < 0) return token.substring(1, len - 1);
        StringBuilder sb = new StringBuilder(len - 2);
        for (int i = 1; i < len - 1; i++) {
            char ch = token.charAt(i);
            if (ch != '\\') {
                sb.append(ch);
                continue;
            }
            char esc = token.charAt(++i);
            switch (esc) {
                case '"':
                    sb.append('"');
                    break;
                case '\\':
                    sb.append('\\');
                    break;
                case '/':
                    sb.append('/');
                    break;
                case 'b':
                    sb.append('\b');
                    break;
                case 'f':
                    sb.append('\f');
                    break;
                case 'n':
                    sb.append('\n');
                    break;
                case 'r':
                    sb.append('\r');
                    break;
                case 't':
                    sb.append('\t');
                    break;
                case 'u':
                    int code = (hexValue(token.charAt(i + 1)) << 12) | (hexValue(token.charAt(i + 2)) << 8)
                        | (hexValue(token.charAt(i + 3)) << 4)
                        | hexValue(token.charAt(i + 4));
                    sb.append((char) code);
                    i += 4;
                    break;
                default:
                    throw bad("Unknown escape");
            }
        }
        return sb.toString();
    }

    private static int asciiIntLength(int v) {
        int len = 1;
        long abs = v;
        if (abs < 0) {
            len++;
            abs = -abs;
        }
        while (abs >= 10) {
            abs /= 10;
            len++;
        }
        return len;
    }

    private static IOException bad(String message) {
        return new IOException(message);
    }

    private static String utf8(byte[] raw) throws IOException {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(raw))
                .toString();
        } catch (CharacterCodingException e) {
            throw bad("Invalid UTF-8");
        }
    }

    private static byte[] bounded(InputStream in, int max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int n;
        while ((n = in.read(buffer)) != -1) {
            if ((long) out.size() + n > max) throw bad("Input size limit");
            out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }

    private static void varint(DataOutputStream out, int n) throws IOException {
        while ((n & ~127) != 0) {
            out.writeByte((n & 127) | 128);
            n >>>= 7;
        }
        out.writeByte(n);
    }

    private static int varint(DataInputStream in) throws IOException {
        int n = 0;
        for (int shift = 0; shift <= 28; shift += 7) {
            int b = in.readUnsignedByte();
            if (shift == 28 && (b & 248) != 0) throw bad("Varint overflow");
            n |= (b & 127) << shift;
            if ((b & 128) == 0) {
                if (shift > 0 && b == 0) throw bad("Noncanonical varint");
                return n;
            }
        }
        throw bad("Varint overflow");
    }

    private static Integer compactInteger(String n) {
        try {
            int i = Integer.parseInt(n);
            return Integer.toString(i)
                .equals(n) && i >= -1073741824
                && i <= 1073741823 ? i : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static void collect(Node n, LinkedHashMap<String, Integer> dict) throws IOException {
        if (n.children != null) {
            for (Node child : n.children) collect(child, dict);
        } else if (n.kind == STRING_REF || n.kind == NUMBER_REF && compactInteger(n.token) == null) {
            Integer occurrences = dict.get(n.token);
            if (occurrences == null) {
                if (dict.size() >= MAX_DICT) throw bad("Dictionary limit");
                dict.put(n.token, 1);
            } else if (occurrences < 3) dict.put(n.token, occurrences + 1);
        }
    }

    private static void writeToken(DataOutputStream out, String token) throws IOException {
        byte[] raw = token.getBytes(StandardCharsets.UTF_8);
        varint(out, raw.length);
        out.write(raw);
    }

    private static String inlineString(DataInputStream in, int bytes) throws IOException {
        if (bytes < 2 || bytes > in.available()) throw bad("Inline string size");
        byte[] raw = new byte[bytes];
        in.readFully(raw);
        String token = utf8(raw);
        if (!isValidStringToken(token)) throw bad("Invalid inline string");
        return token;
    }

    // A local 16 x 16 column. The signed gap from the previous X-run's end preserves unsorted rows too.
    private static boolean writeRuns(DataOutputStream out, Node root) throws IOException {
        if (root.kind != ARRAY || root.children.size() < 16) return false;
        int[] values = new int[5], packed = new int[3 * root.children.size()];
        int x0 = 0, z0 = 0, cursor = 0, i = 0;
        for (Node row : root.children) {
            if (row.kind != ARRAY || row.children.size() != 5) return false;
            for (int j = 0; j < 5; j++) {
                Node cell = row.children.get(j);
                Integer value = cell.kind == NUMBER_REF ? compactInteger(cell.token) : null;
                if (value == null) return false;
                values[j] = value;
            }
            int x = values[0], y = values[1], z = values[2], length = values[3];
            if (i == 0) {
                x0 = x & ~15;
                z0 = z & ~15;
            }
            if ((x & ~15) != x0 || (z & ~15) != z0
                || y < -1048576
                || y >= 1048576
                || length < 1
                || length > 16 - (x & 15)
                || values[4] < 0) return false;
            int start = (y << 8) | ((z & 15) << 4) | (x & 15);
            packed[i++] = zigzag(start - cursor);
            packed[i++] = length;
            packed[i++] = values[4];
            cursor = start + length;
        }
        out.writeByte(RUNS);
        varint(out, root.children.size());
        varint(out, zigzag(x0));
        varint(out, zigzag(z0));
        for (int value : packed) varint(out, value);
        return true;
    }

    private static int zigzag(int n) {
        return (n << 1) ^ (n >> 31);
    }

    private static int signed(DataInputStream in) throws IOException {
        int n = varint(in);
        return (n >>> 1) ^ -(n & 1);
    }

    private static void checkTable(int kind, int rows, int columns, int depth, int nodes, int limit)
        throws IOException {
        if (depth + 2 > MAX_DEPTH || rows < 16
            || columns < 1
            || columns > 32
            || (long) rows * (columns + 1) > MAX_NODES - nodes
            || (long) rows * columns > limit
            || kind == RUNS && (depth != 0 || 12L * rows + 1 > limit)) throw bad("Row table limit");
    }

    private static void readTable(DataInputStream in, int kind, int rows, String[] dict, int[][] cells, int[] kinds)
        throws IOException {
        if (kind == RUNS) {
            readRuns(in, rows, cells, kinds);
            return;
        }
        for (int column = 0; column < cells.length; column++) {
            int columnKind = in.readUnsignedByte(), previous = 0;
            if (columnKind > STRING_REF) throw bad("Invalid row column type");
            kinds[column] = columnKind;
            if (columnKind >= INTEGER) cells[column] = new int[rows];
            for (int row = 0; row < rows; row++) {
                if (columnKind == INTEGER) {
                    long current = (long) previous + signed(in);
                    if (current < -1073741824L || current > 1073741823L) throw bad("Row integer overflow");
                    previous = (int) current;
                    cells[column][row] = previous;
                } else if (columnKind == STRING_REF || columnKind == NUMBER_REF) {
                    int ref = varint(in);
                    if (ref >= dict.length) throw bad("Row dictionary reference");
                    String token = dict[ref];
                    if ((token.charAt(0) == '"') != (columnKind == STRING_REF)) throw bad("Row dictionary token type");
                    cells[column][row] = ref;
                }
            }
        }
    }

    private static void readRuns(DataInputStream in, int rows, int[][] cells, int[] kinds) throws IOException {
        int x0 = signed(in), z0 = signed(in), cursor = 0;
        if (((x0 | z0) & 15) != 0 || rows > in.available() / 3) throw bad("Invalid run column");
        for (int column = 0; column < 5; column++) {
            kinds[column] = INTEGER;
            cells[column] = new int[rows];
        }
        for (int i = 0; i < rows; i++) {
            cursor += signed(in);
            int length = varint(in), palette = varint(in);
            if (cursor < -(1 << 28) || cursor >= (1 << 28)
                || length < 1
                || length > 16 - (cursor & 15)
                || palette > 1073741823) throw bad("Invalid run bounds");
            cells[0][i] = x0 + (cursor & 15);
            cells[1][i] = cursor >> 8;
            cells[2][i] = z0 + ((cursor >>> 4) & 15);
            cells[3][i] = length;
            cells[4][i] = palette;
            cursor += length;
        }
    }

    private static void write(DataOutputStream out, Node n, Map<String, Integer> dict) throws IOException {
        int[] columns = rowColumns(n, dict);
        if (columns != null) {
            out.writeByte(ROWS);
            varint(out, n.children.size());
            varint(out, columns.length);
            for (int column = 0; column < columns.length; column++) {
                out.writeByte(columns[column]);
                int previous = 0;
                for (Node row : n.children) {
                    Node value = row.children.get(column);
                    if (columns[column] == INTEGER) {
                        int current = compactInteger(value.token), delta = current - previous;
                        varint(out, zigzag(delta));
                        previous = current;
                    } else if (columns[column] == NUMBER_REF || columns[column] == STRING_REF)
                        varint(out, dict.get(value.token));
                }
            }
            return;
        }
        Integer value = n.kind == NUMBER_REF ? compactInteger(n.token) : null;
        if (n.kind == STRING_REF && !dict.containsKey(n.token)) {
            out.writeByte(INLINE_STRING);
            writeToken(out, n.token);
        } else if (value != null) {
            out.writeByte(INTEGER);
            varint(out, zigzag(value));
        } else {
            out.writeByte(n.kind);
            if (n.children != null) {
                varint(out, n.kind == OBJECT ? n.children.size() / 2 : n.children.size());
                for (Node child : n.children) write(out, child, dict);
            } else if (n.kind == STRING_REF || n.kind == NUMBER_REF) varint(out, dict.get(n.token));
        }
    }

    private static int[] rowColumns(Node n, Map<String, Integer> dict) {
        if (n.kind != ARRAY || n.children.size() < 16) return null;
        Node first = n.children.get(0);
        if (first.kind != ARRAY || first.children.isEmpty() || first.children.size() > 32) return null;
        int[] kinds = new int[first.children.size()], previous = new int[kinds.length];
        for (int i = 0; i < kinds.length; i++) {
            Node value = first.children.get(i);
            if (value.children != null) return null;
            kinds[i] = value.kind == NUMBER_REF && compactInteger(value.token) != null ? INTEGER : value.kind;
        }
        for (Node row : n.children) {
            if (row.kind != ARRAY || row.children.size() != kinds.length) return null;
            for (int i = 0; i < kinds.length; i++) {
                Node value = row.children.get(i);
                if (value.children != null) return null;
                int kind = value.kind == NUMBER_REF && compactInteger(value.token) != null ? INTEGER : value.kind;
                if (kind != kinds[i]) return null;
                if (kind == STRING_REF && !dict.containsKey(value.token)) return null;
                if (kind == INTEGER) {
                    int current = compactInteger(value.token);
                    long delta = (long) current - previous[i];
                    if (delta < -1073741824L || delta > 1073741823L) return null;
                    previous[i] = current;
                }
            }
        }
        return kinds;
    }

    private static void render(Node n, StringBuilder out) {
        if (n.children == null) {
            out.append(n.token);
            return;
        }
        out.append(n.kind == OBJECT ? '{' : '[');
        for (int i = 0; i < n.children.size(); i++) {
            if (i > 0) out.append(n.kind == OBJECT && (i & 1) == 1 ? ':' : ',');
            render(n.children.get(i), out);
        }
        out.append(n.kind == OBJECT ? '}' : ']');
    }

    private static final class Node {

        final int kind;
        final String token;
        final List<Node> children;

        Node(int kind, String token, List<Node> children) {
            this.kind = kind;
            this.token = token;
            this.children = children;
        }
    }

    private static final class Parser {

        final String s;
        int at, nodes;

        Parser(String s) {
            this.s = s;
        }

        void ws() {
            while (at < s.length()
                && (s.charAt(at) == ' ' || s.charAt(at) == '\n' || s.charAt(at) == '\r' || s.charAt(at) == '\t')) at++;
        }

        Node value(int depth) throws IOException {
            ws();
            if (depth > MAX_DEPTH || ++nodes > MAX_NODES || at >= s.length()) throw bad("JSON structure limit");
            int start = at;
            char c = s.charAt(at++);
            if (c == '[' || c == '{') {
                List<Node> children = new ArrayList<>();
                ws();
                char end = c == '[' ? ']' : '}';
                if (at < s.length() && s.charAt(at) == end) {
                    at++;
                    return new Node(c == '[' ? ARRAY : OBJECT, null, children);
                }
                while (true) {
                    Node child = value(depth + 1);
                    if (c == '{') {
                        if (child.kind != STRING_REF) throw bad("Expected object key");
                        children.add(child);
                        ws();
                        if (at >= s.length() || s.charAt(at++) != ':') throw bad("Expected colon");
                        child = value(depth + 1);
                    }
                    children.add(child);
                    ws();
                    if (at >= s.length()) throw bad("Unclosed container");
                    char separator = s.charAt(at++);
                    if (separator == end) break;
                    if (separator != ',') throw bad("Expected comma");
                }
                return new Node(c == '[' ? ARRAY : OBJECT, null, children);
            }
            if (c == '"') {
                boolean closed = false;
                while (at < s.length()) {
                    char ch = s.charAt(at++);
                    if (ch == '"') {
                        closed = true;
                        break;
                    }
                    if (ch < 32) throw bad("Control in string");
                    if (ch == '\\') {
                        if (at >= s.length()) throw bad("Broken string escape");
                        char escape = s.charAt(at++);
                        if (escape == 'u') {
                            for (int i = 0; i < 4; i++)
                                if (at >= s.length() || "0123456789abcdefABCDEF".indexOf(s.charAt(at++)) < 0)
                                    throw bad("Broken unicode escape");
                        } else if ("\"\\/bfnrt".indexOf(escape) < 0) throw bad("Unknown escape");
                    }
                }
                if (!closed) throw bad("Unclosed string");
                return new Node(STRING_REF, s.substring(start, at), null);
            }
            while (at < s.length() && ",]} \r\n\t".indexOf(s.charAt(at)) < 0) at++;
            String token = s.substring(start, at);
            int kind;
            if ("null".equals(token)) kind = NIL;
            else if ("false".equals(token)) kind = FALSE;
            else if ("true".equals(token)) kind = TRUE;
            else if (NUMBER.matcher(token)
                .matches()) kind = NUMBER_REF;
            else throw bad("Invalid JSON token");
            return new Node(kind, token, null);
        }
    }

    private static final class Decoder {

        final DataInputStream in;
        final String[] dict;
        final int[] dictUtf8Lengths;
        final int limit;
        final StringBuilder out;
        int nodes;
        int utf8Bytes;

        Decoder(DataInputStream in, String[] dict, int[] dictUtf8Lengths, int limit, int payloadLength) {
            this.in = in;
            this.dict = dict;
            this.dictUtf8Lengths = dictUtf8Lengths;
            this.limit = limit;
            int initialCap = Math.min(limit, Math.max(256, Math.min(payloadLength, MAX_BYTES / 4) * 4));
            this.out = new StringBuilder(initialCap);
        }

        void addBytes(int bytes) throws IOException {
            if ((long) utf8Bytes + bytes > limit) throw bad("Expanded size limit");
            utf8Bytes += bytes;
        }

        void appendAscii(String s) throws IOException {
            addBytes(s.length());
            out.append(s);
        }

        void appendChar(char c) throws IOException {
            addBytes(1);
            out.append(c);
        }

        void appendInt(int v) throws IOException {
            addBytes(asciiIntLength(v));
            out.append(v);
        }

        void appendDict(int ref) throws IOException {
            addBytes(dictUtf8Lengths[ref]);
            out.append(dict[ref]);
        }

        void value(int depth, boolean key) throws IOException {
            if (depth > MAX_DEPTH || ++nodes > MAX_NODES) throw bad("Decoded structure limit");
            int kind = in.readUnsignedByte();
            if (key && kind != STRING_REF && kind != INLINE_STRING) throw bad("Nonstring object key");
            if (kind == NIL) appendAscii("null");
            else if (kind == FALSE) appendAscii("false");
            else if (kind == TRUE) appendAscii("true");
            else if (kind == INTEGER) {
                int n = varint(in);
                appendInt((n >>> 1) ^ -(n & 1));
            } else if (kind == NUMBER_REF || kind == STRING_REF) {
                int ref = varint(in);
                if (ref >= dict.length) throw bad("Dictionary reference limit");
                String s = dict[ref];
                if ((s.charAt(0) == '"') != (kind == STRING_REF)) throw bad("Dictionary token type");
                appendDict(ref);
            } else if (kind == INLINE_STRING) {
                int bytes = varint(in);
                addBytes(bytes);
                out.append(inlineString(in, bytes));
            } else if (kind == ROWS || kind == RUNS) {
                int rows = varint(in), columns = kind == RUNS ? 5 : varint(in);
                checkTable(kind, rows, columns, depth, nodes, limit);
                nodes += rows * (columns + 1);
                int[][] cells = new int[columns][];
                int[] kinds = new int[columns];
                readTable(in, kind, rows, dict, cells, kinds);
                appendChar('[');
                for (int row = 0; row < rows; row++) {
                    if (row > 0) appendChar(',');
                    appendChar('[');
                    for (int column = 0; column < columns; column++) {
                        if (column > 0) appendChar(',');
                        int columnKind = kinds[column];
                        if (columnKind == INTEGER) appendInt(cells[column][row]);
                        else if (columnKind == STRING_REF || columnKind == NUMBER_REF) appendDict(cells[column][row]);
                        else appendAscii(columnKind == NIL ? "null" : columnKind == FALSE ? "false" : "true");
                    }
                    appendChar(']');
                }
                appendChar(']');
            } else if (kind == ARRAY || kind == OBJECT) {
                int count = varint(in);
                if (count > MAX_NODES - nodes || count > in.available()) throw bad("Container count limit");
                appendChar(kind == ARRAY ? '[' : '{');
                for (int i = 0; i < count; i++) {
                    if (i > 0) appendChar(',');
                    value(depth + 1, kind == OBJECT);
                    if (kind == OBJECT) {
                        appendChar(':');
                        value(depth + 1, false);
                    }
                }
                appendChar(kind == ARRAY ? ']' : '}');
            } else throw bad("Unknown token tag");
        }
    }

    private static final class VisitorDecoder {

        final DataInputStream in;
        final String[] dict;
        final int[] dictUtf8Lengths;
        final String[] unescapedDict;
        final int limit;
        final Visitor visitor;
        int nodes;
        int utf8Bytes;

        VisitorDecoder(DataInputStream in, String[] dict, int[] dictUtf8Lengths, int limit, Visitor visitor) {
            this.in = in;
            this.dict = dict;
            this.dictUtf8Lengths = dictUtf8Lengths;
            this.unescapedDict = new String[dict.length];
            this.limit = limit;
            this.visitor = visitor;
        }

        void addBytes(int bytes) throws IOException {
            if ((long) utf8Bytes + bytes > limit) throw bad("Expanded size limit");
            utf8Bytes += bytes;
        }

        String unescaped(int ref) throws IOException {
            String cached = unescapedDict[ref];
            if (cached == null) {
                cached = unescapeString(dict[ref]);
                unescapedDict[ref] = cached;
            }
            return cached;
        }

        void value(int depth, boolean key) throws IOException {
            if (depth > MAX_DEPTH || ++nodes > MAX_NODES) throw bad("Decoded structure limit");
            int kind = in.readUnsignedByte();
            if (key && kind != STRING_REF && kind != INLINE_STRING) throw bad("Nonstring object key");
            if (kind == NIL) {
                addBytes(4);
                visitor.visitNull();
            } else if (kind == FALSE) {
                addBytes(5);
                visitor.visitBoolean(false);
            } else if (kind == TRUE) {
                addBytes(4);
                visitor.visitBoolean(true);
            } else if (kind == INTEGER) {
                int n = varint(in);
                int v = (n >>> 1) ^ -(n & 1);
                addBytes(asciiIntLength(v));
                visitor.visitInt(v);
            } else if (kind == NUMBER_REF || kind == STRING_REF) {
                int ref = varint(in);
                if (ref >= dict.length) throw bad("Dictionary reference limit");
                String s = dict[ref];
                if ((s.charAt(0) == '"') != (kind == STRING_REF)) throw bad("Dictionary token type");
                addBytes(dictUtf8Lengths[ref]);
                if (key) visitor.visitKey(unescaped(ref));
                else if (kind == STRING_REF) visitor.visitString(unescaped(ref));
                else visitor.visitNumber(s);
            } else if (kind == INLINE_STRING) {
                int bytes = varint(in);
                addBytes(bytes);
                String s = unescapeString(inlineString(in, bytes));
                if (key) visitor.visitKey(s);
                else visitor.visitString(s);
            } else if (kind == ROWS || kind == RUNS) {
                int rows = varint(in), columns = kind == RUNS ? 5 : varint(in);
                checkTable(kind, rows, columns, depth, nodes, limit);
                nodes += rows * (columns + 1);
                int[][] cells = new int[columns][];
                int[] kinds = new int[columns];
                readTable(in, kind, rows, dict, cells, kinds);
                addBytes(2 + (rows - 1));
                visitor.beginArray(rows);
                int rowOverhead = 2 + (columns - 1);
                for (int row = 0; row < rows; row++) {
                    addBytes(rowOverhead);
                    visitor.beginArray(columns);
                    for (int column = 0; column < columns; column++) {
                        int columnKind = kinds[column];
                        if (columnKind == INTEGER) {
                            int v = cells[column][row];
                            addBytes(asciiIntLength(v));
                            visitor.visitInt(v);
                        } else if (columnKind == STRING_REF) {
                            int ref = cells[column][row];
                            addBytes(dictUtf8Lengths[ref]);
                            visitor.visitString(unescaped(ref));
                        } else if (columnKind == NUMBER_REF) {
                            int ref = cells[column][row];
                            addBytes(dictUtf8Lengths[ref]);
                            visitor.visitNumber(dict[ref]);
                        } else if (columnKind == NIL) {
                            addBytes(4);
                            visitor.visitNull();
                        } else if (columnKind == FALSE) {
                            addBytes(5);
                            visitor.visitBoolean(false);
                        } else {
                            addBytes(4);
                            visitor.visitBoolean(true);
                        }
                    }
                    visitor.endArray();
                }
                visitor.endArray();
            } else if (kind == ARRAY || kind == OBJECT) {
                int count = varint(in);
                if (count > MAX_NODES - nodes || count > in.available()) throw bad("Container count limit");
                addBytes(1);
                if (kind == ARRAY) visitor.beginArray(count);
                else visitor.beginObject(count);
                for (int i = 0; i < count; i++) {
                    if (i > 0) addBytes(1);
                    value(depth + 1, kind == OBJECT);
                    if (kind == OBJECT) {
                        addBytes(1);
                        value(depth + 1, false);
                    }
                }
                addBytes(1);
                if (kind == ARRAY) visitor.endArray();
                else visitor.endObject();
            } else throw bad("Unknown token tag");
        }
    }
}
