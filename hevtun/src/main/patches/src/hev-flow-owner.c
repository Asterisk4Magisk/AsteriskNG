// Copyright 2026, Asterisk4Magisk contributors
// SPDX-License-Identifier: GPL-3.0

#include "hev-flow-metadata.h"
#include "hev-logger.h"
#include <hev-task.h>
#include <hev-task-io-poll.h>
#include <lwip/udp.h>
#include <arpa/inet.h>
#include <errno.h>
#include <ifaddrs.h>
#include <linux/inet_diag.h>
#include <linux/netlink.h>
#include <linux/rtnetlink.h>
#include <linux/sock_diag.h>
#include <unistd.h>

static int destroy_fd = -1;
static HevSocks5SessionUDP *owners[256];

void hev_flow_owner_open(void) {
    int fd = socket(AF_NETLINK, SOCK_DGRAM | SOCK_NONBLOCK | SOCK_CLOEXEC, NETLINK_SOCK_DIAG);
    struct sockaddr_nl addr = {.nl_family = AF_NETLINK, .nl_groups =
        (1U << (SKNLGRP_INET_UDP_DESTROY - 1)) | (1U << (SKNLGRP_INET6_UDP_DESTROY - 1))};
    if (fd >= 0 && bind(fd, (void *)&addr, sizeof(addr)) == 0) {
        destroy_fd = fd;
    } else {
        if (fd >= 0) close(fd);
        LOG_W("UDP socket lifetime notifications unavailable");
    }
}

void hev_flow_owner_close(void) {
    if (destroy_fd >= 0) close(destroy_fd);
    destroy_fd = -1;
}

struct candidate {
    uint32_t uid;
    uint64_t cookie;
    int ambiguous;
};

static void consider(struct candidate *best, const struct inet_diag_msg *msg, const uint8_t *src, int width) {
    static const uint8_t zero[16];
    static const uint8_t mapped_any[16] = {[10] = 255, [11] = 255};
    if (memcmp(msg->id.idiag_src, src, width) && memcmp(msg->id.idiag_src, zero, width) &&
        !(width == 16 && !memcmp(src, mapped_any, 12) && !memcmp(msg->id.idiag_src, mapped_any, 16))) return;
    /* A connected UDP socket can still sendto a different destination. */
    uint64_t cookie = ((uint64_t)msg->id.idiag_cookie[1] << 32) | msg->id.idiag_cookie[0];
    if (!best->cookie) {
        best->uid = msg->idiag_uid;
        best->cookie = cookie;
    } else if (cookie != best->cookie) {
        best->ambiguous = 1;
    }
}

/* UDP inet_diag exact requests miss unconnected sockets. Filter the dump in the kernel. */
static int query(int fd, int family, uint16_t local_port, const uint8_t *src, struct candidate *best) {
    struct {
        struct nlmsghdr header;
        struct inet_diag_req_v2 request;
        struct rtattr bytecode;
        struct inet_diag_bc_op ops[2];
    } q = {
        .header = {.nlmsg_len = sizeof(q), .nlmsg_type = SOCK_DIAG_BY_FAMILY, .nlmsg_flags = NLM_F_REQUEST | NLM_F_DUMP},
        .request = {.sdiag_family = family, .sdiag_protocol = IPPROTO_UDP, .idiag_states = ~0U},
        .bytecode = {.rta_type = INET_DIAG_REQ_BYTECODE, .rta_len = RTA_LENGTH(sizeof(q.ops))},
        .ops = {{.code = INET_DIAG_BC_S_EQ, .yes = sizeof(q.ops), .no = sizeof(q.ops) + 4}, {.no = local_port}},
    };
    struct sockaddr_nl kernel = {.nl_family = AF_NETLINK};
    if (sendto(fd, &q, sizeof(q), 0, (void *)&kernel, sizeof(kernel)) != sizeof(q)) return -1;
    for (;;) {
        uint32_t buffer[1024];
        ssize_t n = recv(fd, buffer, sizeof(buffer), MSG_TRUNC);
        if (n < 0 && errno == EINTR) continue;
        if (n <= 0 || (size_t)n > sizeof(buffer)) return -1;
        for (struct nlmsghdr *h = (void *)buffer; NLMSG_OK(h, n); h = NLMSG_NEXT(h, n)) {
            if (h->nlmsg_flags & NLM_F_DUMP_INTR) return -1;
            if (h->nlmsg_type == NLMSG_DONE) return 0;
            if (h->nlmsg_type == NLMSG_ERROR) return -1;
            if (h->nlmsg_type == SOCK_DIAG_BY_FAMILY && h->nlmsg_len >= NLMSG_LENGTH(sizeof(struct inet_diag_msg)))
                consider(best, NLMSG_DATA(h), src, family == AF_INET ? 4 : 16);
        }
    }
}

static int local_address(int family, const uint8_t *src) {
    struct ifaddrs *interfaces;
    if (getifaddrs(&interfaces) != 0) return 0;
    int found = 0;
    for (struct ifaddrs *it = interfaces; it && !found; it = it->ifa_next) {
        const struct sockaddr *a = it->ifa_addr;
        if (!a || a->sa_family != family) continue;
        if (family == AF_INET) found = !memcmp(src, &((const struct sockaddr_in *)a)->sin_addr, 4);
        else found = !memcmp(src, &((const struct sockaddr_in6 *)a)->sin6_addr, 16);
    }
    freeifaddrs(interfaces);
    return found;
}

void hev_flow_owner_attach(HevSocks5SessionUDP *session) {
    if (destroy_fd < 0) return;
    const ip_addr_t *local = &session->pcb->remote_ip;
    int family = IP_IS_V6(local) ? AF_INET6 : AF_INET;
    const uint8_t *src = IP_IS_V6(local) ? (void *)ip_2_ip6(local)->addr : (void *)&ip_2_ip4(local)->addr;

    /* A wildcard local socket must never attribute a forwarded hotspot client. */
    if (!local_address(family, src)) return;

    int fd = socket(AF_NETLINK, SOCK_DGRAM | SOCK_NONBLOCK | SOCK_CLOEXEC, NETLINK_SOCK_DIAG);
    if (fd < 0) return;
    struct candidate best = {0};
    int result = query(fd, family, session->pcb->remote_port, src, &best);
    if (!result && family == AF_INET) {
        uint8_t src6[16] = {[10] = 255, [11] = 255};
        memcpy(src6 + 12, src, 4);
        result = query(fd, AF_INET6, session->pcb->remote_port, src6, &best);
    }
    close(fd);
    if (result || !best.cookie || best.ambiguous) return;
    unsigned bucket = session->pcb->remote_port % 256;
    session->flow_uid = best.uid;
    session->flow_cookie = best.cookie;
    session->flow_next = owners[bucket];
    owners[bucket] = session;
}

void hev_flow_owner_detach(HevSocks5SessionUDP *session) {
    if (!session->flow_cookie || session->flow_cookie == UINT64_MAX) return;
    HevSocks5SessionUDP **p = &owners[session->pcb->remote_port % 256];
    while (*p && *p != session) p = &(*p)->flow_next;
    if (*p) *p = session->flow_next;
    session->flow_cookie = 0;
}

static void retire(HevSocks5SessionUDP *session) {
    hev_flow_owner_detach(session);
    /* Stop matching new ingress immediately; its task releases the PCB on exit. */
    session->flow_cookie = UINT64_MAX;
    session->pcb->remote_port = 0;
    hev_socks5_session_terminate(HEV_SOCKS5_SESSION(session));
}

static void retire_all(void) {
    for (unsigned i = 0; i < 256; ++i)
        while (owners[i]) retire(owners[i]);
}

// Return 1 when the batch budget was consumed, even on repeated ENOBUFS.
static int drain_destroy_events(void) {
    for (unsigned i = 0; i < 128; ++i) {
        uint32_t buffer[2048];
        ssize_t n = recv(destroy_fd, buffer, sizeof(buffer), MSG_DONTWAIT | MSG_TRUNC);
        if (n < 0 && errno == EINTR) continue;
        if (n < 0 && errno == EAGAIN) return 0;
        if (n > (ssize_t)sizeof(buffer) || (n < 0 && errno == ENOBUFS)) {
            /* A missed destroy could leave an obsolete owner. Reopen on the next datagram. */
            retire_all();
            continue;
        }
        if (n <= 0) return -1;
        for (struct nlmsghdr *h = (void *)buffer; NLMSG_OK(h, n); h = NLMSG_NEXT(h, n)) {
            if (h->nlmsg_type != SOCK_DIAG_BY_FAMILY || h->nlmsg_len < NLMSG_LENGTH(sizeof(struct inet_diag_msg))) continue;
            const struct inet_diag_msg *msg = NLMSG_DATA(h);
            uint64_t cookie = ((uint64_t)msg->id.idiag_cookie[1] << 32) | msg->id.idiag_cookie[0];
            unsigned bucket = ntohs(msg->id.idiag_sport) % 256;
            for (HevSocks5SessionUDP *s = owners[bucket], *next; s; s = next) {
                next = s->flow_next;
                if (s->flow_cookie == cookie) retire(s);
            }
        }
    }
    return 1;
}

void hev_flow_owner_wait(int stop_fd) {
    if (destroy_fd < 0) return;
    HevTaskIOPollFD fds[] = {{stop_fd, POLLIN, 0}, {destroy_fd, POLLIN, 0}};
    int timeout = -1;
    for (;;) {
        int count = hev_task_io_poll(fds, 2, timeout);
        if (count < 0 && errno == EINTR) continue;
        if (count < 0 || fds[0].revents) break;
        int more = drain_destroy_events();
        if (more < 0) break;
        // Check for stop and continue without relying on a new edge.
        timeout = more ? 0 : -1;
        if (more) hev_task_yield(HEV_TASK_YIELD);
    }
    hev_task_del_fd(hev_task_self(), destroy_fd);
    hev_flow_owner_close();
    retire_all();
}
