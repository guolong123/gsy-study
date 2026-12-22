package com.dsh.study;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/**
 * 跟读评分：客观（逐词比对）+ 主观（模型评价）。
 */
public class Score {

    /** 客观评分结果 */
    public static class Result {
        public int accuracy;          // 读对率
        public int total;             // 原文词数
        public int matched;
        public int wrong;
        public int missing;
        public int wpm;               // 语速
        public List<Words.Op> ops;
        public String heardText = "";
    }

    /**
     * 客观评分：把原文和识别结果逐词对齐。
     */
    public static Result objective(String refText, JSONObject asr) {
        return objective(refText, asr, false);
    }

    /** zh=true 时按字比对（中文没有空格） */
    public static Result objective(String refText, JSONObject asr, boolean zh) {
        Result r = new Result();
        String heard = asr.optString("text", "");
        r.heardText = heard;

        String[] ref = zh ? Words.splitZh(refText) : Words.split(refText);
        String[] got = zh ? Words.splitZh(heard) : Words.split(heard);
        r.total = ref.length;

        List<Words.Op> ops = Words.align(ref, got);
        r.ops = ops;
        for (Words.Op o : ops) {
            if (o.status == Words.MATCH) r.matched++;
            else if (o.status == Words.WRONG) r.wrong++;
            else r.missing++;
        }
        r.accuracy = Words.accuracy(ops);

        // 语速：识别到的词数 / 音频时长
        double dur = asr.optDouble("duration", 0);
        if (dur <= 0) {
            JSONArray segs = asr.optJSONArray("segments");
            if (segs != null && segs.length() > 0) {
                JSONObject last = segs.optJSONObject(segs.length() - 1);
                if (last != null) dur = last.optDouble("end", 0);
            }
        }
        r.wpm = Words.wpm(got.length, dur);
        return r;
    }

    /**
     * 主观评价：把原文、识别结果、客观数据交给模型打分。
     */
    public static JSONObject subjective(String refText, Result obj) throws Exception {
        String sys = "你是一位耐心的英语口语老师，正在点评中国学生的朗读。"
                + "严格只输出 JSON，不要多余文字。";
        String user = "课文原文：\n\"" + refText + "\"\n\n"
                + "学生实际读出来（语音识别结果）：\n\"" + obj.heardText + "\"\n\n"
                + "客观数据：应读 " + obj.total + " 词，读对 " + obj.matched + " 词，"
                + "读错 " + obj.wrong + " 词，漏读 " + obj.missing + " 词，"
                + "读对率 " + obj.accuracy + "%，语速约 " + obj.wpm + " 词/分钟。\n\n"
                + "请给出评价：\n"
                + "1. score：总分 0-100（综合读得准不准、完整不完整）；\n"
                + "2. fluency：流利度打分 0-100；\n"
                + "3. completeness：完整度打分 0-100；\n"
                + "4. comment：一句话鼓励性点评（中文）；\n"
                + "5. advice：3 条具体改进建议（中文，每条 20 字以内）。\n\n"
                + "输出 JSON：{\"score\":85,\"fluency\":80,\"completeness\":90,"
                + "\"comment\":\"...\",\"advice\":[\"...\",\"...\",\"...\"]}";
        return Api.chatJson(sys, user);
    }
}
