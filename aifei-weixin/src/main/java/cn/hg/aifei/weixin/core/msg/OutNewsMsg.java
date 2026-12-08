/*
 * Copyright 2011-2035 詹波 (aifei.cn)
 *
 * https://aifei.cn
 */

package cn.hg.aifei.weixin.core.msg;

import cn.hg.aifei.weixin.WxConsts;
import java.util.ArrayList;
import java.util.List;

/**
 * 图文回复
 */
public class OutNewsMsg extends OutMsg {

    private final List<News> articles = new ArrayList<>();

    public OutNewsMsg() {
        super(WxConsts.ReplyType.NEWS);
    }

    public List<News> getArticles() {
        return articles;
    }

    public OutNewsMsg addArticle(News article) {
        articles.add(article);
        return this;
    }

    public OutNewsMsg addArticle(String title, String description, String picUrl, String url) {
        return addArticle(new News(title, description, picUrl, url));
    }
}
