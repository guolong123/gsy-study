package com.dsh.study;

import java.util.ArrayList;
import java.util.List;

/**
 * 科目注册表。上层路由就是按 id 分发到各科目的界面。
 * 加新科目（数学 / 语文）时：在 SUBJECTS 里加一条，enabled=true，
 * 再写对应的 SubjectActivity 即可。
 */
public class Subject {

    public String id;          // english / math / chinese
    public String name;        // 英语
    public String en;          // English
    public String desc;        // 一句话说明
    public int iconRes;
    public int color;
    public boolean enabled;

    public Subject(String id, String name, String en, String desc, int iconRes, int color, boolean enabled) {
        this.id = id;
        this.name = name;
        this.en = en;
        this.desc = desc;
        this.iconRes = iconRes;
        this.color = color;
        this.enabled = enabled;
    }

    private static List<Subject> list;

    public static List<Subject> all() {
        if (list == null) {
            list = new ArrayList<>();
            list.add(new Subject("english", "英语", "English",
                    "每日阅读 · 朗读 · 跟读评分 · 生词卡",
                    R.drawable.ic_book, Ui.PRIMARY, true));
            list.add(new Subject("math", "数学", "Math",
                    "口算训练 · 应用题 · 错题本",
                    R.drawable.ic_math, Ui.CORAL, true));
            list.add(new Subject("chinese", "语文", "Chinese",
                    "古诗文 · 拼音 · 朗读背诵",
                    R.drawable.ic_chinese, Ui.GREEN, true));
        }
        return list;
    }

    public static Subject byId(String id) {
        for (Subject s : all()) {
            if (s.id.equals(id)) return s;
        }
        return null;
    }
}
