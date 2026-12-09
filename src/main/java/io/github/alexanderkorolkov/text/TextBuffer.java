package io.github.alexanderkorolkov.text;

final class TextBuffer implements CharSequence {
    private static final int CHUNK_SIZE = 1024;
    private Node root;
    private int length;
    private String flatCache;

    TextBuffer() {}

    TextBuffer(String value) {
        if (value != null && !value.isEmpty()) {
            root = build(value);
            length = value.length();
            flatCache = value;
        }
    }

    private TextBuffer(TextBuffer source) {
        root = source.root;
        length = source.length;
        flatCache = source.flatCache;
    }

    TextBuffer copy() {
        return new TextBuffer(this);
    }

    void clear() {
        root = null;
        length = 0;
        flatCache = "";
    }

    boolean isFlattened() {
        return flatCache != null;
    }

    boolean sharesContentWith(TextBuffer other) {
        return other != null && root == other.root;
    }

    @Override
    public int length() {
        return length;
    }

    public boolean isEmpty() {
        return length == 0;
    }

    @Override
    public char charAt(int index) {
        if (index < 0 || index >= length) throw new IndexOutOfBoundsException("Index: " + index + ", length: " + length);
        Node node = root;
        int remaining = index;
        while (node != null) {
            int leftLength = nodeLength(node.left);
            if (remaining < leftLength) {
                node = node.left;
            } else if (remaining < leftLength + node.value.length()) {
                return node.value.charAt(remaining - leftLength);
            } else {
                remaining -= leftLength + node.value.length();
                node = node.right;
            }
        }
        throw new IndexOutOfBoundsException("Index: " + index + ", length: " + length);
    }

    public int codePointAt(int index) {
        char first = charAt(index);
        if (Character.isHighSurrogate(first) && index + 1 < length) {
            char second = charAt(index + 1);
            if (Character.isLowSurrogate(second)) return Character.toCodePoint(first, second);
        }
        return first;
    }

    public int codePointBefore(int index) {
        if (index <= 0 || index > length) throw new IndexOutOfBoundsException("Index: " + index);
        char second = charAt(index - 1);
        if (Character.isLowSurrogate(second) && index > 1) {
            char first = charAt(index - 2);
            if (Character.isHighSurrogate(first)) return Character.toCodePoint(first, second);
        }
        return second;
    }

    public String substring(int start) {
        return substring(start, length);
    }

    public String substring(int start, int end) {
        if (start < 0 || end < start || end > length) throw new IndexOutOfBoundsException(start + ".." + end + ", length=" + length);
        if (start == end) return "";
        if (start == 0 && end == length) return toString();
        TextField.substringLengthAllocated += end - start;
        StringBuilder result = new StringBuilder(end - start);
        appendRange(root, 0, start, end, result);
        return result.toString();
    }

    @Override
    public CharSequence subSequence(int start, int end) {
        return substring(start, end);
    }

    public int indexOf(char value) {
        return indexOf(value, 0);
    }

    public int indexOf(char value, int fromIndex) {
        return findIndex(root, value, Math.max(0, fromIndex), 0);
    }

    public int newlineCount() {
        return nodeNewlineCount(root);
    }

    public int countNewlinesBefore(int index) {
        int safeIndex = Math.max(0, Math.min(index, length));
        int count = 0;
        int base = 0;
        Node node = root;
        while (node != null) {
            int leftLength = nodeLength(node.left);
            int chunkStart = base + leftLength;
            int chunkEnd = chunkStart + node.value.length();
            if (safeIndex <= chunkStart) {
                node = node.left;
            } else {
                count += nodeNewlineCount(node.left);
                int localEnd = Math.min(node.value.length(), safeIndex - chunkStart);
                count += countChar(node.value, '\n', localEnd);
                if (safeIndex <= chunkEnd) return count;
                base = chunkEnd;
                node = node.right;
            }
        }
        return count;
    }

    public int countTabs(int start, int end) {
        int safeStart = Math.max(0, Math.min(start, length));
        int safeEnd = Math.max(safeStart, Math.min(end, length));
        return countTabsBefore(safeEnd) - countTabsBefore(safeStart);
    }

    private int countTabsBefore(int index) {
        int safeIndex = Math.max(0, Math.min(index, length));
        int count = 0;
        int base = 0;
        Node node = root;
        while (node != null) {
            int leftLength = nodeLength(node.left);
            int chunkStart = base + leftLength;
            int chunkEnd = chunkStart + node.value.length();
            if (safeIndex <= chunkStart) {
                node = node.left;
            } else {
                count += nodeTabCount(node.left);
                int localEnd = Math.min(node.value.length(), safeIndex - chunkStart);
                count += countChar(node.value, '\t', localEnd);
                if (safeIndex <= chunkEnd) return count;
                base = chunkEnd;
                node = node.right;
            }
        }
        return count;
    }

    public int findNewline(int ordinal) {
        if (ordinal < 0 || ordinal >= newlineCount()) return -1;
        return findNewline(root, ordinal, 0);
    }

    public boolean regionMatches(int offset, String value, int valueOffset, int count) {
        if (offset < 0 || valueOffset < 0 || count < 0 || offset > length - count || valueOffset > value.length() - count) return false;
        return substring(offset, offset + count).regionMatches(0, value, valueOffset, count);
    }

    public boolean contentEquals(String value) {
        return value != null && value.length() == length && toString().contentEquals(value);
    }

    public String replace(char oldValue, char newValue) {
        return toString().replace(oldValue, newValue);
    }

    void replace(int start, int end, String value) {
        if (start < 0 || end < start || end > length) throw new IndexOutOfBoundsException(start + ".." + end);
        String inserted = value == null ? "" : value;
        if (start == end && inserted.isEmpty()) return;
        Split first = split(root, start);
        Split second = split(first.right, end - start);
        root = concat(concat(first.left, build(inserted)), second.right);
        length += inserted.length() - (end - start);
        flatCache = null;
    }

    private Node build(String value) {
        Node result = null;
        int offset = 0;
        while (offset < value.length()) {
            int end = Math.min(value.length(), offset + CHUNK_SIZE);
            if (end < value.length() && Character.isHighSurrogate(value.charAt(end - 1)) && Character.isLowSurrogate(value.charAt(end))) end--;
            result = merge(result, new Node(value.substring(offset, end), nextPriority(), null, null));
            offset = end;
        }
        return result;
    }

    private static int nextPriority() {
        // Mimics the behavior of SplitMix64, but for int states.
        // Can't produce a duplicate priority until over 4 billion priorities have been generated.
        int value = PRIORITY_COUNTER.getAndAdd(0x9E3779B9);
        // This is the best 32-bit hash using this pattern as of November 30, 2026.
        // https://github.com/skeeto/hash-prospector/issues/19#issuecomment-7119943144
        value = (value ^ (value >>> 16)) * 0xe00332d3;
        value = (value ^ (value >>> 15)) * 0x549a3597;
        return value ^ value >>> 15;
    }

    private static Node merge(Node left, Node right) {
        if (left == null) return right;
        if (right == null) return left;
        if (Integer.compareUnsigned(left.priority, right.priority) >= 0) {
            return new Node(left.value, left.priority, left.newlinesInValue, left.tabsInValue, left.left, merge(left.right, right));
        }
        return new Node(right.value, right.priority, right.newlinesInValue, right.tabsInValue, merge(left, right.left), right.right);
    }

    private static Node concat(Node left, Node right) {
        if (left == null) return right;
        if (right == null) return left;
        if (lastChunkLength(left) + firstChunkLength(right) > CHUNK_SIZE * 2) return merge(left, right);
        Boundary last = popLast(left);
        Boundary first = popFirst(right);
        Node middle = new Node(last.value + first.value, nextPriority(), null, null);
        return merge(merge(last.rest, middle), first.rest);
    }

    private static int lastChunkLength(Node node) {
        while (node.right != null) node = node.right;
        return node.value.length();
    }

    private static int firstChunkLength(Node node) {
        while (node.left != null) node = node.left;
        return node.value.length();
    }

    private static Boundary popLast(Node node) {
        if (node.right == null) return new Boundary(node.left, node.value);
        Boundary boundary = popLast(node.right);
        return new Boundary(new Node(node.value, node.priority, node.newlinesInValue, node.tabsInValue, node.left, boundary.rest), boundary.value);
    }

    private static Boundary popFirst(Node node) {
        if (node.left == null) return new Boundary(node.right, node.value);
        Boundary boundary = popFirst(node.left);
        return new Boundary(new Node(node.value, node.priority, node.newlinesInValue, node.tabsInValue, boundary.rest, node.right), boundary.value);
    }

    private static Split split(Node node, int index) {
        if (node == null) return new Split(null, null);
        int leftLength = nodeLength(node.left);
        int valueEnd = leftLength + node.value.length();
        if (index < leftLength) {
            Split split = split(node.left, index);
            return new Split(split.left, new Node(node.value, node.priority, node.newlinesInValue, node.tabsInValue, split.right, node.right));
        }
        if (index > valueEnd) {
            Split split = split(node.right, index - valueEnd);
            return new Split(new Node(node.value, node.priority, node.newlinesInValue, node.tabsInValue, node.left, split.left), split.right);
        }
        int local = index - leftLength;
        if (local == 0) return new Split(node.left, new Node(node.value, node.priority, node.newlinesInValue, node.tabsInValue, null, node.right));
        if (local == node.value.length()) return new Split(new Node(node.value, node.priority, node.newlinesInValue, node.tabsInValue, node.left, null), node.right);
        Node leftPart = new Node(node.value.substring(0, local), nextPriority(), null, null);
        Node rightPart = new Node(node.value.substring(local), nextPriority(), null, null);
        return new Split(merge(node.left, leftPart), merge(rightPart, node.right));
    }

    private static int nodeLength(Node node) {
        return node == null ? 0 : node.length;
    }

    private static int nodeNewlineCount(Node node) {
        return node == null ? 0 : node.newlineCount;
    }

    private static int nodeTabCount(Node node) {
        return node == null ? 0 : node.tabCount;
    }

    private static int countChar(String value, char target, int end) {
        int count = 0;
        for (int i = 0; i < end; i++) if (value.charAt(i) == target) count++;
        return count;
    }

    private static int findChar(String value, char target, int ordinal) {
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) == target && ordinal-- == 0) return i;
        }
        return -1;
    }

    private static int findNewline(Node node, int ordinal, int base) {
        int leftCount = nodeNewlineCount(node.left);
        int leftLength = nodeLength(node.left);
        if (ordinal < leftCount) return findNewline(node.left, ordinal, base);
        ordinal -= leftCount;
        if (ordinal < node.newlinesInValue) return base + leftLength + findChar(node.value, '\n', ordinal);
        ordinal -= node.newlinesInValue;
        return findNewline(node.right, ordinal, base + leftLength + node.value.length());
    }

    private static int findIndex(Node node, char value, int fromIndex, int base) {
        if (node == null) return -1;
        int leftLength = nodeLength(node.left);
        int chunkStart = base + leftLength;
        int chunkEnd = chunkStart + node.value.length();
        if (fromIndex < chunkStart) {
            int found = findIndex(node.left, value, fromIndex, base);
            if (found >= 0) return found;
        }
        if (fromIndex < chunkEnd) {
            int local = node.value.indexOf(value, Math.max(0, fromIndex - chunkStart));
            if (local >= 0) return chunkStart + local;
        }
        return findIndex(node.right, value, Math.max(fromIndex, chunkEnd), chunkEnd);
    }

    private static void appendRange(Node node, int base, int start, int end, StringBuilder result) {
        if (node == null || start >= end) return;
        int leftLength = nodeLength(node.left);
        int chunkStart = base + leftLength;
        int chunkEnd = chunkStart + node.value.length();
        if (start < chunkStart) appendRange(node.left, base, start, Math.min(end, chunkStart), result);
        if (start < chunkEnd && end > chunkStart) {
            int localStart = Math.max(0, start - chunkStart);
            int localEnd = Math.min(node.value.length(), end - chunkStart);
            if (localEnd > localStart) result.append(node.value, localStart, localEnd);
        }
        if (end > chunkEnd) appendRange(node.right, chunkEnd, Math.max(start, chunkEnd), end, result);
    }

    @Override
    public String toString() {
        if (flatCache != null) return flatCache;
        if (root == null) return flatCache = "";
        StringBuilder result = new StringBuilder(length);
        appendAll(root, result);
        return flatCache = result.toString();
    }

    private static void appendAll(Node node, StringBuilder result) {
        if (node == null) return;
        appendAll(node.left, result);
        result.append(node.value);
        appendAll(node.right, result);
    }

    private static final java.util.concurrent.atomic.AtomicInteger PRIORITY_COUNTER = new java.util.concurrent.atomic.AtomicInteger();

    private static final class Node {
        private final String value;
        private final int priority;
        private final Node left;
        private final Node right;
        private final int length;
        private final int newlinesInValue;
        private final int newlineCount;
        private final int tabsInValue;
        private final int tabCount;

        private Node(String value, int priority, Node left, Node right) {
            this(value, priority, countChar(value, '\n', value.length()), countChar(value, '\t', value.length()), left, right);
        }

        private Node(String value, int priority, int newlinesInValue, int tabsInValue, Node left, Node right) {
            this.value = value;
            this.priority = priority;
            this.left = left;
            this.right = right;
            this.length = nodeLength(left) + value.length() + nodeLength(right);
            this.newlinesInValue = newlinesInValue;
            this.newlineCount = nodeNewlineCount(left) + newlinesInValue + nodeNewlineCount(right);
            this.tabsInValue = tabsInValue;
            this.tabCount = nodeTabCount(left) + tabsInValue + nodeTabCount(right);
        }
    }

    private static final class Split {
        private final Node left;
        private final Node right;

        private Split(Node left, Node right) {
            this.left = left;
            this.right = right;
        }
    }

    private static final class Boundary {
        private final Node rest;
        private final String value;

        private Boundary(Node rest, String value) {
            this.rest = rest;
            this.value = value;
        }
    }
}
