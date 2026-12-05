// Copyright 2026, Asterisk4Magisk contributors
// SPDX-License-Identifier: GPL-3.0

#include "hev-flow-metadata.h"
#include "hev-socks5-session-tcp.h"
#include "hev-socks5-tunnel.h"
#include <hev-task-io-socket.h>
#include <lwip/tcp.h>
#include <lwip/udp.h>
#include <errno.h>
#include <stdlib.h>

void hev_flow_run(HevSocks5Session *self) {
    HevConfigServer *srv = hev_config_get_socks5_server();
    HevSocks5Client *client = HEV_SOCKS5_CLIENT(self);
    HevSocks5SessionIface *iface;
    if (HEV_SOCKS5(self)->type == HEV_SOCKS5_TYPE_TCP) {
        HevSocks5SessionTCP *tcp = HEV_SOCKS5_SESSION_TCP(self);
        HevSocks5Addr dst;
        uint8_t header[FLOW_METADATA_MAX_HEADER];
        size_t n, sent = 0;
        if (!tcp->pcb || hev_socks5_client_connect(client, srv->addr, srv->port) < 0) return;
        // Connecting yields; a client reset can clear the PCB while we wait.
        if (!tcp->pcb) return;
        hev_socks5_addr_from_lwip(&dst, &tcp->pcb->local_ip, tcp->pcb->local_port);
        n = hev_flow_header(header, &tcp->pcb->remote_ip, tcp->pcb->remote_port, &dst, 0, FLOW_METADATA_UNKNOWN_UID);
        if (!n) return;
        while (sent < n) {
            int res = hev_task_io_socket_send(
                HEV_SOCKS5(self)->fd, header + sent, n - sent, 0, hev_socks5_task_io_yielder, self);
            if (res <= 0) return;
            sent += res;
        }
    } else {
        if (HEV_SOCKS5_SESSION_UDP(self)->flow_cookie == UINT64_MAX) return;
        struct sockaddr_in6 address;
        HevSocks5Addr dst;
        HevSocks5ClientClass *klass = HEV_OBJECT_GET_CLASS(client);
        int family = HEV_SOCKS5_ADDR_FAMILY_UNSPEC;
        if (hev_socks5_name_into_sockaddr6(srv->addr, srv->port, &address, &family) < 0) return;
        hev_socks5_addr_from_sockaddr6(&dst, &address);
        if (klass->set_upstream_addr(client, &dst) < 0) return;
    }
    hev_socks5_set_timeout(HEV_SOCKS5(self),
        HEV_SOCKS5(self)->type == HEV_SOCKS5_TYPE_TCP
            ? hev_config_get_misc_tcp_read_write_timeout()
            : hev_config_get_misc_udp_read_write_timeout());
    iface = HEV_OBJECT_GET_IFACE(self, HEV_SOCKS5_SESSION_TYPE);
    iface->splicer(self);
}

int hev_flow_sendmmsg(HevSocks5SessionUDP *self, HevSocks5UDPMsg *msgv, unsigned int count,
    HevTaskIOYielder yielder) {
    if (self->flow_cookie == UINT64_MAX) {
        errno = ECANCELED;
        return -1;
    }
    unsigned int i;
    struct mmsghdr messages[count];
    struct iovec iov[count * 2];
    uint8_t headers[count][FLOW_METADATA_MAX_HEADER];
    memset(messages, 0, sizeof(messages));
    for (i = 0; i < count; i++) {
        size_t n = hev_flow_header(
            headers[i], &self->pcb->remote_ip, self->pcb->remote_port, msgv[i].addr, 1,
            self->flow_cookie ? self->flow_uid : FLOW_METADATA_UNKNOWN_UID);
        if (!n) return -1;
        iov[2 * i] = (struct iovec){headers[i], n};
        iov[2 * i + 1] = (struct iovec){msgv[i].buf, msgv[i].len};
        messages[i].msg_hdr.msg_iov = &iov[2 * i];
        messages[i].msg_hdr.msg_iovlen = 2;
    }
    return hev_task_io_socket_sendmmsg(self->base.fd, messages, count, MSG_WAITALL, yielder, self);
}

int hev_flow_recvmmsg(HevSocks5SessionUDP *self, HevSocks5UDPMsg *msgv, unsigned int count, void **large) {
    if (self->flow_cookie == UINT64_MAX) {
        errno = ECANCELED;
        return -1;
    }
    /* One tunnel I/O thread. This function never yields while using these tails. */
    static uint8_t tails[16][UINT16_MAX];
    int i;
    int res;
    if (count > 16) count = 16;
    struct mmsghdr messages[count];
    struct iovec iov[count][2];
    memset(messages, 0, sizeof(messages));
    for (i = 0; i < count; i++) {
        iov[i][0] = (struct iovec){msgv[i].buf, msgv[i].len};
        iov[i][1] = (struct iovec){tails[i], sizeof(tails[i])};
        messages[i].msg_hdr.msg_iov = iov[i];
        messages[i].msg_hdr.msg_iovlen = 2;
    }
    res = recvmmsg(self->base.fd, messages, count, MSG_DONTWAIT, NULL);
    size_t total = 0;
    for (i = 0; i < res; i++) {
        if (messages[i].msg_len > msgv[i].len) total += messages[i].msg_len;
    }
    uint8_t *next = NULL;
    if (total) {
        *large = malloc(total);
        next = *large;
    }
    for (i = 0; i < res; i++) {
        struct sockaddr_storage source, destination;
        size_t size = messages[i].msg_len;
        size_t head = msgv[i].len;
        size_t n = flow_metadata_decode(msgv[i].buf, size < head ? size : head, &source, &destination,
            hev_config_get_socks5_server()->pass);
        if (!n || (messages[i].msg_hdr.msg_flags & MSG_TRUNC) || (size > head && !next)) {
            msgv[i].addr = NULL;
            msgv[i].len = 0;
            continue;
        }
        if (size > head) {
            memcpy(next, msgv[i].buf, head);
            memcpy(next + head, tails[i], size - head);
            msgv[i].buf = next;
            next += size;
        }
        msgv[i].addr = msgv[i].buf;
        if (source.ss_family == AF_INET) {
            struct sockaddr_in *address = (void *)&source;
            msgv[i].addr->atype = HEV_SOCKS5_ADDR_TYPE_IPV4;
            msgv[i].addr->ipv4.port = address->sin_port;
            memcpy(msgv[i].addr->ipv4.addr, &address->sin_addr, 4);
        } else {
            hev_socks5_addr_from_sockaddr6(msgv[i].addr, (void *)&source);
        }
        msgv[i].buf = (char *)msgv[i].buf + n;
        msgv[i].len = messages[i].msg_len - n;
    }
    return res;
}
