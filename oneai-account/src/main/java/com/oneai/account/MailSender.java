package com.oneai.account;

/**
 * 邮件发送抽象：默认实现写日志，接入生产邮件服务时替换为真实实现即可。
 */
public interface MailSender {

    void send(String to, String subject, String content);
}
