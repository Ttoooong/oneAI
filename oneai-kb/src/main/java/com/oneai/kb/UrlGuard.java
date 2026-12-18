package com.oneai.kb;

import com.oneai.common.error.ApiException;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Locale;

/**
 * 外链地址的安全校验，阻断 SSRF（服务端请求伪造）。
 *
 * <p>链接入库是用户可控输入，若不做校验，攻击者可以让服务器去访问
 * 云元数据服务（{@code 169.254.169.254}）、内网服务或回环地址，
 * 并把响应内容读回来 —— 相当于内网代理。
 *
 * <p>校验要点（依据 OWASP SSRF 防护清单）：
 * <ul>
 *   <li>只允许 http / https 协议；</li>
 *   <li>拒绝带 userinfo 的地址（{@code http://a@b@host} 之类的解析歧义）；</li>
 *   <li>把主机名解析成 IP 后逐个检查，不能只依赖字符串判断；</li>
 *   <li>按显式网段拦截，而不是只用 {@code InetAddress} 的几个谓词 ——
 *       {@code isSiteLocalAddress()} 不覆盖 IPv6 的 fc00::/7 唯一本地地址，
 *       也不覆盖 CGNAT 100.64.0.0/10；</li>
 *   <li>IPv4 映射的 IPv6 地址（::ffff:127.0.0.1）要按 IPv4 判断。</li>
 * </ul>
 */
public final class UrlGuard {

    /** 禁止访问的 IPv4 网段。 */
    private static final List<Cidr> BLOCKED_V4 = List.of(
            new Cidr("0.0.0.0", 8),          // 本网络
            new Cidr("10.0.0.0", 8),         // 私有网
            new Cidr("100.64.0.0", 10),      // CGNAT / 运营商级 NAT
            new Cidr("127.0.0.0", 8),        // 回环
            new Cidr("169.254.0.0", 16),     // 链路本地，含云元数据 169.254.169.254
            new Cidr("172.16.0.0", 12),      // 私有网
            new Cidr("192.0.0.0", 24),       // IETF 协议专用
            new Cidr("192.168.0.0", 16),     // 私有网
            new Cidr("198.18.0.0", 15),      // 基准测试
            new Cidr("224.0.0.0", 4),        // 组播
            new Cidr("240.0.0.0", 4));       // 保留

    /** 禁止访问的 IPv6 网段。 */
    private static final List<Cidr> BLOCKED_V6 = List.of(
            new Cidr("::", 128),              // 未指定
            new Cidr("::1", 128),             // 回环
            new Cidr("fc00::", 7),            // 唯一本地地址（IPv6 私有网）
            new Cidr("fe80::", 10),           // 链路本地
            new Cidr("ff00::", 8),            // 组播
            new Cidr("2002::", 16),           // 6to4，内嵌 IPv4
            new Cidr("64:ff9b::", 96));       // NAT64，内嵌 IPv4

    private UrlGuard() {
    }

    /**
     * 校验外部链接是否可以抓取。
     *
     * @param url 用户提交的链接
     * @return 规范化后的 URI
     * @throws ApiException 协议不允许、地址不可达或指向内网时
     */
    public static URI validate(String url) {
        if (url == null || url.isBlank()) {
            throw ApiException.validation("请填写链接地址");
        }
        URI uri;
        try {
            uri = URI.create(url.strip());
        } catch (IllegalArgumentException ex) {
            throw ApiException.validation("链接格式不正确");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw ApiException.validation("只支持 http 或 https 链接");
        }
        if (uri.getUserInfo() != null && !uri.getUserInfo().isBlank()) {
            // http://expected@evil.com 这类写法会让人误读实际主机
            throw ApiException.validation("链接不能包含用户名或密码");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw ApiException.validation("链接缺少主机名");
        }
        // 主机名可能是 IP 字面量，也可能是域名；统一交给解析器处理
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(host);
        } catch (UnknownHostException ex) {
            throw ApiException.validation("无法解析链接主机名：" + host);
        }
        if (addresses.length == 0) {
            throw ApiException.validation("无法解析链接主机名：" + host);
        }
        for (InetAddress address : addresses) {
            if (isBlocked(address)) {
                throw ApiException.validation("不允许访问内网或保留地址：" + host);
            }
        }
        return uri;
    }

    /** 判断某个解析结果是否落在禁止网段内。 */
    public static boolean isBlocked(InetAddress address) {
        InetAddress target = unwrapIpv4Mapped(address);
        if (target instanceof Inet4Address) {
            byte[] bytes = target.getAddress();
            for (Cidr cidr : BLOCKED_V4) {
                if (cidr.contains(bytes)) {
                    return true;
                }
            }
            return false;
        }
        if (target instanceof Inet6Address) {
            byte[] bytes = target.getAddress();
            for (Cidr cidr : BLOCKED_V6) {
                if (cidr.contains(bytes)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 把 ::ffff:127.0.0.1 这类 IPv4 映射地址还原成 IPv4 再判断。 */
    private static InetAddress unwrapIpv4Mapped(InetAddress address) {
        if (!(address instanceof Inet6Address v6)) {
            return address;
        }
        byte[] bytes = v6.getAddress();
        boolean mapped = true;
        for (int i = 0; i < 10; i++) {
            if (bytes[i] != 0) {
                mapped = false;
                break;
            }
        }
        if (mapped && (bytes[10] & 0xFF) == 0xFF && (bytes[11] & 0xFF) == 0xFF) {
            byte[] v4 = new byte[]{bytes[12], bytes[13], bytes[14], bytes[15]};
            try {
                return InetAddress.getByAddress(v4);
            } catch (UnknownHostException ignored) {
                return address;
            }
        }
        return address;
    }

    /** 一个 IP 网段，用于按前缀长度判断地址归属。 */
    private record Cidr(byte[] network, int prefixBits) {

        Cidr(String network, int prefixBits) {
            this(toBytes(network), prefixBits);
        }

        boolean contains(byte[] address) {
            if (address.length != network.length) {
                return false;
            }
            int fullBytes = prefixBits / 8;
            int remainingBits = prefixBits % 8;
            for (int i = 0; i < fullBytes; i++) {
                if (address[i] != network[i]) {
                    return false;
                }
            }
            if (remainingBits == 0) {
                return true;
            }
            int mask = (0xFF00 >> remainingBits) & 0xFF;
            return (address[fullBytes] & mask) == (network[fullBytes] & mask);
        }

        private static byte[] toBytes(String literal) {
            if (literal.indexOf(':') >= 0) {
                return toIpv6Bytes(literal);
            }
            String[] parts = literal.split("\\.");
            byte[] bytes = new byte[4];
            for (int i = 0; i < 4; i++) {
                bytes[i] = (byte) Integer.parseInt(parts[i]);
            }
            return bytes;
        }

        private static byte[] toIpv6Bytes(String literal) {
            // 处理 :: 压缩写法
            String head = literal;
            String tail = "";
            int compress = literal.indexOf("::");
            if (compress >= 0) {
                head = literal.substring(0, compress);
                tail = literal.substring(compress + 2);
            }
            List<String> headGroups = head.isEmpty() ? List.of() : List.of(head.split(":"));
            List<String> tailGroups = tail.isEmpty() ? List.of() : List.of(tail.split(":"));
            int total = 8;
            int present = headGroups.size() + tailGroups.size();
            int fill = total - present;
            java.util.List<String> groups = new java.util.ArrayList<>(headGroups);
            for (int i = 0; i < fill; i++) {
                groups.add("0");
            }
            groups.addAll(tailGroups);
            byte[] bytes = new byte[16];
            for (int i = 0; i < 8 && i < groups.size(); i++) {
                String group = groups.get(i);
                if (group.isEmpty()) {
                    continue;
                }
                int value = Integer.parseInt(group, 16);
                bytes[i * 2] = (byte) (value >> 8);
                bytes[i * 2 + 1] = (byte) value;
            }
            return bytes;
        }
    }
}
