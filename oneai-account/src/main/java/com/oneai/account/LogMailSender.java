package com.oneai.account;

import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * 开发环境邮件实现：把邮件内容写入日志，便于本地验证邮箱验证与找回密码流程。
 *
 * <p>只在 dev / local / test profile 下生效。生产环境必须提供真正的邮件实现
 * （SMTP 或第三方邮件服务），否则应用启动会因缺少 MailSender Bean 而失败 ——
 * 这样可以避免「生产环境把密码重置令牌打进日志」这种严重问题。
 *
 * <p>即便在开发环境，日志里的令牌也会被脱敏，避免日志被收集或转发时造成凭据泄漏。
 */
@Profile({"dev", "local", "test"})
@Component
public class LogMailSender implements MailSender {

    private static final Logger log = LoggerFactory.getLogger(LogMailSender.class);

    /** 匹配正文里的令牌参数，无论它是 query 还是路径片段。 */
    private static final Pattern TOKEN = Pattern.compile(
            "(?i)((?:token|code|secret|password|ticket)=)[A-Za-z0-9._~+/=-]{8,}");

    @Override
    public void send(String to, String subject, String text) {
        log.info("邮件发送 -> {} | {} | {}", to, subject, redact(text));
    }

    /** 把令牌类参数替换成掩码，保留可排查性但不暴露凭据。 */
    static String redact(String text) {
        if (text == null || text.isBlank()) {
            return text;
        }
        return TOKEN.matcher(text).replaceAll("$1***");
    }
}
