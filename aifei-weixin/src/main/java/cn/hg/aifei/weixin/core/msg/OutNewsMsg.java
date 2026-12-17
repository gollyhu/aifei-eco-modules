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

    private final List<NewsArticle> articles = new ArrayList<>();

    public OutNewsMsg() {
        super(WxConsts.ReplyType.NEWS);
    }

    public List<NewsArticle> getArticles() {
        return articles;
    }

    public OutNewsMsg addArticle(NewsArticle article) {
        articles.add(article);
        return this;
    }

    public OutNewsMsg addArticle(String title, String description, String picUrl, String url) {
        return addArticle(new NewsArticle(title, description, picUrl, url));
    }
}
