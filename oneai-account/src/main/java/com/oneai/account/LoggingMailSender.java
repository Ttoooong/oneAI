package com.oneai.account;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 默认邮件实现：把验证/重置链接打印到日志，便于本地与私有化部署直接取用。
 */
@Component
public class LoggingMailSender implements MailSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingMailSender.class);

    @Override
    public void send(String to, String subject, String content) {
        log.info("mail to={} subject={} content={}", to, subject, content);
    }
}
