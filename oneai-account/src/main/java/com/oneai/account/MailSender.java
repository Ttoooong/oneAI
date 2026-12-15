package com.oneai.account;

/**
 * 邮件发送抽象。默认实现只写日志，生产环境可替换为 SMTP / 第三方邮件服务。
 */
public interface MailSender {

    void send(String to, String subject, String text);
}
