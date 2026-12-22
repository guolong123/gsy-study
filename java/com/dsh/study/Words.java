package com.dsh.study;

import java.util.ArrayList;
import java.util.List;

/** 英文分词与逐词对齐（用于跟读评分） */
public class Words {

    /** 切出单词并归一化（小写、去标点） */
    /** 中文：按字切分（去掉标点和空白），用于背诵比对 */
    public static String[] splitZh(String text) {
        if (text == null) return new String[0];
        List<String> out = new ArrayList<>();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isLetterOrDigit(c)) out.add(String.valueOf(c));
        }
        return out.toArray(new String[0]);
    }

    public static String[] split(String text) {
        if (text == null) return new String[0];
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isLetterOrDigit(c) || c == '\'') {
                cur.append(c);
            } else if (cur.length() > 0) {
                out.add(cur.toString().toLowerCase());
                cur.setLength(0);
            }
        }
        if (cur.length() > 0) out.add(cur.toString().toLowerCase());
        return out.toArray(new String[0]);
    }

    /** 原文里每个单词的 [start,end) 字符位置 */
    public static int[][] spans(String text) {
        List<int[]> out = new ArrayList<>();
        if (text == null) return new int[0][];
        int start = -1;
        for (int i = 0; i <= text.length(); i++) {
            boolean ok = i < text.length()
                    && (Character.isLetterOrDigit(text.charAt(i)) || text.charAt(i) == '\'');
            if (ok && start < 0) start = i;
            if (!ok && start >= 0) {
                out.add(new int[]{start, i});
                start = -1;
            }
        }
        return out.toArray(new int[0][]);
    }

    /** 对齐结果里每个原文词的状态 */
    public static final int MATCH = 0;   // 读对
    public static final int MISSING = 1; // 漏读
    public static final int WRONG = 2;   // 读错

    public static class Op {
        public int status;
        public int refIndex;      // 原文下标
        public String heard;      // 实际听到的词（读错时为识别到的词）

        Op(int s, int r, String h) {
            status = s;
            refIndex = r;
            heard = h;
        }
    }

    /**
     * 用「编辑距离」把原文词序列和识别词序列对齐。
     *
     * 之前用 LCS + 贪心，一旦识别结果比原文长（多出语气词、重复词），
     * 后面就会整串错位，出现「读对 15 / 读错 143 / 漏读 0」这种离谱结果。
     * 编辑距离允许「跳过识别里多出来的词」而不消耗原文，能把这种情况分开。
     */
    public static List<Op> align(String[] ref, String[] heard) {
        int n = ref.length, m = heard.length;
        int[][] dp = new int[n + 1][m + 1];
        for (int i = 0; i <= n; i++) dp[i][0] = i;
        for (int j = 0; j <= m; j++) dp[0][j] = j;
        for (int i = 1; i <= n; i++) {
            for (int j = 1; j <= m; j++) {
                int cost = similar(ref[i - 1], heard[j - 1]) ? 0 : 1;
                int best = Math.min(dp[i - 1][j] + 1, dp[i][j - 1] + 1);
                best = Math.min(best, dp[i - 1][j - 1] + cost);
                dp[i][j] = best;
            }
        }
        // 回溯
        List<Op> rev = new ArrayList<>();
        int i = n, j = m;
        while (i > 0 || j > 0) {
            if (i > 0 && j > 0 && similar(ref[i - 1], heard[j - 1])
                    && dp[i][j] == dp[i - 1][j - 1]) {
                rev.add(new Op(MATCH, i - 1, heard[j - 1]));
                i--; j--;
            } else if (i > 0 && j > 0 && dp[i][j] == dp[i - 1][j - 1] + 1) {
                rev.add(new Op(WRONG, i - 1, heard[j - 1]));
                i--; j--;
            } else if (i > 0 && dp[i][j] == dp[i - 1][j] + 1) {
                rev.add(new Op(MISSING, i - 1, null));
                i--;
            } else {
                j--;   // 识别里多出来的词，直接跳过
            }
        }
        List<Op> ops = new ArrayList<>(rev.size());
        for (int k = rev.size() - 1; k >= 0; k--) ops.add(rev.get(k));
        return ops;
    }

    /** 两个词是否算「读对」：完全相同，或只有一个字母的差异（口音/单复数/时态） */
    public static boolean similar(String a, String b) {
        if (a.equals(b)) return true;
        int la = a.length(), lb = b.length();
        if (Math.abs(la - lb) > 1) return false;
        if (Math.min(la, lb) < 4) return false;
        return editDistance(a, b) <= 1;
    }

    private static int editDistance(String a, String b) {
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(prev[j] + 1, cur[j - 1] + 1), prev[j - 1] + cost);
            }
            int[] t = prev; prev = cur; cur = t;
        }
        return prev[b.length()];
    }

    /** 读对率 0-100 */
    public static int accuracy(List<Op> ops) {
        if (ops.isEmpty()) return 0;
        int ok = 0;
        for (Op o : ops) if (o.status == MATCH) ok++;
        return Math.round(ok * 100f / ops.size());
    }

    /**
     * LCS 对齐，返回匹配的下标对 [refIndex, heardIndex]，按顺序。
     * 用于把「朗读时间戳」对到「原文单词」上。
     */
    public static List<int[]> alignIndices(String[] ref, String[] heard) {
        int n = ref.length, m = heard.length;
        int[][] dp = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--) {
            for (int j = m - 1; j >= 0; j--) {
                if (ref[i].equals(heard[j])) dp[i][j] = dp[i + 1][j + 1] + 1;
                else dp[i][j] = Math.max(dp[i + 1][j], dp[i][j + 1]);
            }
        }
        List<int[]> out = new ArrayList<>();
        int i = 0, j = 0;
        while (i < n && j < m) {
            if (ref[i].equals(heard[j])) {
                out.add(new int[]{i, j});
                i++;
                j++;
            } else if (dp[i + 1][j] >= dp[i][j + 1]) {
                i++;
            } else {
                j++;
            }
        }
        return out;
    }

    /** 语速（词/分钟） */
    public static int wpm(int words, double seconds) {
        if (seconds <= 0.5) return 0;
        return (int) Math.round(words / seconds * 60);
    }
}
