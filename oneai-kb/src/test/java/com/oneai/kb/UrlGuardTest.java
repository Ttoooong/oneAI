package com.oneai.kb;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.oneai.common.error.ApiException;
import java.net.InetAddress;
import org.junit.jupiter.api.Test;

/**
 * 外链地址校验：阻断 SSRF。
 */
class UrlGuardTest {

    @Test
    void 允许普通公网地址() {
        assertThat(UrlGuard.validate("https://example.com/page")).isNotNull();
        assertThat(UrlGuard.validate("http://example.com")).isNotNull();
    }

    @Test
    void 拒绝内网与保留地址() {
        assertBlocked("http://127.0.0.1/");
        assertBlocked("http://127.1.2.3/");
        assertBlocked("http://10.0.0.5/");
        assertBlocked("http://172.16.0.1/");
        assertBlocked("http://192.168.1.1/");
        assertBlocked("http://169.254.169.254/latest/meta-data/");
        assertBlocked("http://0.0.0.0/");
        assertBlocked("http://100.64.0.1/");
    }

    @Test
    void 拒绝本地主机名() {
        assertBlocked("http://localhost/");
        assertBlocked("http://localhost:8080/");
    }

    @Test
    void 拒绝非http协议() {
        assertBlocked("file:///etc/passwd");
        assertBlocked("ftp://example.com/");
        assertBlocked("gopher://example.com/");
        assertBlocked("jar:file:///tmp/a.jar!/b");
    }

    @Test
    void 拒绝带用户信息的地址() {
        assertBlocked("http://expected@127.0.0.1/");
        assertBlocked("http://user:pass@example.com@127.0.0.1/");
    }

    @Test
    void 拒绝数字编码的回环地址() {
        // 2130706433 == 0x7F000001 == 127.0.0.1
        assertBlocked("http://2130706433/");
        assertBlocked("http://0x7f000001/");
    }

    @Test
    void 拒绝IPv6回环与唯一本地地址() throws Exception {
        assertThat(UrlGuard.isBlocked(InetAddress.getByName("::1"))).isTrue();
        assertThat(UrlGuard.isBlocked(InetAddress.getByName("fd12:3456::1"))).isTrue();
        assertThat(UrlGuard.isBlocked(InetAddress.getByName("fe80::1"))).isTrue();
    }

    @Test
    void 拒绝IPv4映射的IPv6地址() throws Exception {
        assertThat(UrlGuard.isBlocked(InetAddress.getByName("::ffff:127.0.0.1"))).isTrue();
    }

    @Test
    void 允许公网地址() throws Exception {
        assertThat(UrlGuard.isBlocked(InetAddress.getByName("93.184.216.34"))).isFalse();
        assertThat(UrlGuard.isBlocked(InetAddress.getByName("2606:2800:220:1:248:1893:25c8:1946"))).isFalse();
    }

    private static void assertBlocked(String url) {
        assertThatThrownBy(() -> UrlGuard.validate(url))
                .as("应当拒绝：" + url)
                .isInstanceOf(ApiException.class);
    }
}
