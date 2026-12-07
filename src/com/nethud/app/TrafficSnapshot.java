package com.nethud.app;

/*
 * Сырой срез данных для классификации состояния канала.
 *
 * dnsRtt / httpsTtfb хранят трёхзначную семантику проб:
 *
 *   NetSnapshot.RESPONSE_UNKNOWN (-2)  данных нет;
 *   NetSnapshot.RESPONSE_LOSS    (-1)  проба провалилась;
 *   >= 0                               задержка в мс.
 *
 * Булево сжатие здесь запрещено: оно уничтожает
 * различие «нет данных» / «известный отказ».
 */
final class TrafficSnapshot {

    final double rxBps;
    final double txBps;

    final long dnsRtt;
    final long httpsTtfb;

    final boolean networkAvailable;
    final boolean foreground;

    final long timestamp;

    TrafficSnapshot(
            double rxBps,
            double txBps,
            long dnsRtt,
            long httpsTtfb,
            boolean networkAvailable,
            boolean foreground,
            long timestamp) {

        this.rxBps = rxBps;
        this.txBps = txBps;

        this.dnsRtt = dnsRtt;
        this.httpsTtfb = httpsTtfb;

        this.networkAvailable = networkAvailable;
        this.foreground = foreground;

        this.timestamp = timestamp;
    }
}
