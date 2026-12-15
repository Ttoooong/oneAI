package com.oneai.account;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 开发环境邮件实现：把邮件内容写入日志，便于本地验证邮箱验证与找回密码流程。
 */
@Component
public class LogMailSender implements MailSender {

    private static final Logger log = LoggerFactory.getLogger(LogMailSender.class);

    @Override
    public void send(String to, String subject, String text) {
        log.info("邮件发送 -> {} | {} | {}", to, subject, text);
    }
}
