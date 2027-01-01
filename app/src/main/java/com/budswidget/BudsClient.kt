package com.budswidget

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Conexión corta a los Buds: conecta, lee batería y modo, opcionalmente cambia el modo y cierra. */
object BudsClient {
    private val lock = Any()

    private class State {
        var l = -1
        var r = -1
        var c = -1
        var mode = -1
        var gotStatus = false
        var gotExt = false
        var ncSeen = false
        var ncAck = false
        var ackValue = -1
        var needVerify = false
        var placement = -1
    }

    private fun u(b: Byte): Int = b.toInt() and 0xFF

    private fun hex(b: ByteArray): String = b.joinToString(" ") { "%02X".format(it) }

    /** Devuelve "" si todo fue bien o un mensaje de error corto. */
    fun run(ctx: Context, want: Int?): String {
        synchronized(lock) {
            val log = StringBuilder()
            val st = State()
            var err: String
            try {
                err = session(ctx, want, log, st)
            } catch (e: Exception) {
                log.append("EXC ").append(e.toString()).append('\n')
                err = "Error de conexión"
            }
            if (err.isEmpty() && st.needVerify && want != null) {
                // Reconectamos y leemos el estado real para confirmar el cambio.
                log.append("-- verificando --\n")
                Thread.sleep(400)
                val st2 = State()
                var e2: String
                try {
                    e2 = session(ctx, null, log, st2)
                } catch (e: Exception) {
                    log.append("EXC ").append(e.toString()).append('\n')
                    e2 = "No pude verificar el cambio"
                }
                if (st2.gotStatus) {
                    st.l = st2.l
                    st.r = st2.r
                    st.c = st2.c
                    st.mode = st2.mode
                    if (st2.placement >= 0) st.placement = st2.placement
                    st.gotStatus = true
                }
                err = if (e2.isNotEmpty()) "No pude verificar el cambio"
                else if (st2.mode == want) ""
                else "Los Buds no aceptaron el cambio"
            }
            val p = Store.prefs(ctx).edit()
            if (st.gotStatus) {
                p.putInt("l", st.l).putInt("r", st.r).putInt("c", st.c)
                p.putLong("ts", System.currentTimeMillis())
            }
            if (st.mode >= 0) p.putInt("mode", st.mode)
            if (st.placement >= 0) p.putInt("pl", st.placement)
            p.putString("msg", err)
            p.putString("log", log.toString().takeLast(6000))
            p.apply()
            return err
        }
    }

    @SuppressLint("MissingPermission")
    private fun session(ctx: Context, want: Int?, log: StringBuilder, st: State): String {
        if (ctx.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            return "Abre la app y da permiso"
        }
        val adapter = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
        if (adapter == null || !adapter.isEnabled) return "Bluetooth apagado"
        val cands = candidates(ctx, adapter)
        if (cands.isEmpty()) return "No hay Buds emparejados"

        // Solo probamos los Buds que el móvil tiene conectados ahora mismo (audio).
        val connected = connectedAddresses(ctx, adapter)
        log.append("conectados (audio): ").append(connected?.joinToString() ?: "?").append('\n')
        val live = if (connected == null) cands else cands.filter { it.address in connected }
        if (live.isEmpty()) return "Los Buds no están conectados al móvil"

        var found: BluetoothSocket? = null
        outer@ for (d in live) {
            for (attempt in 0..1) {
                log.append("probando ").append(d.name).append(' ').append(d.address)
                    .append(" intento ").append(attempt + 1).append('\n')
                val timeout = if (live.size > 1) 3000L else if (attempt == 0) 5000L else 3000L
                // Primero la conexión "insegura" (es la que ha funcionado con los Buds3 Pro).
                val s = openSocket(d, log, timeout, attempt == 0)
                if (s != null) {
                    found = s
                    Store.prefs(ctx).edit().putString("good", d.address).apply()
                    break@outer
                }
                Thread.sleep(400)
            }
        }
        val socket = found ?: return "Sin conexión con los Buds"
        try {
            val input = socket.inputStream
            val output = socket.outputStream
            val parser = Protocol.Parser()
            val buf = ByteArray(1024)

            fun send(id: Int, payload: ByteArray) {
                val pkt = Protocol.encode(id, payload)
                output.write(pkt)
                output.flush()
                log.append("TX ").append(hex(pkt)).append('\n')
            }

            fun pump(ms: Long, done: () -> Boolean) {
                val end = System.currentTimeMillis() + ms
                while (System.currentTimeMillis() < end && !done()) {
                    val n = input.available()
                    if (n > 0) {
                        val r = input.read(buf, 0, minOf(n, buf.size))
                        if (r < 0) break
                        for (m in parser.feed(buf, r)) {
                            val p = m.payload
                            log.append("RX id=").append(m.id).append(' ').append(hex(p)).append('\n')
                            when (m.id) {
                                Protocol.ID_EXT_STATUS -> {
                                    if (p.size >= 13) {
                                        st.l = u(p[2])
                                        st.r = u(p[3])
                                        st.c = u(p[7])
                                        st.mode = u(p[12])
                                        st.placement = u(p[6])
                                        st.gotStatus = true
                                        st.gotExt = true
                                    }
                                }
                                Protocol.ID_STATUS -> {
                                    if (p.size >= 7 && !st.gotExt) {
                                        st.l = u(p[1])
                                        st.r = u(p[2])
                                        st.c = u(p[6])
                                        st.gotStatus = true
                                    }
                                }
                                Protocol.ID_NC_UPDATE -> {
                                    if (p.isNotEmpty()) {
                                        st.mode = u(p[0])
                                        st.ncSeen = true
                                    }
                                }
                                Protocol.ID_ACK -> {
                                    // Confirmación universal: [id del mensaje confirmado, valor]
                                    if (p.size >= 2 && u(p[0]) == Protocol.ID_NC) {
                                        st.ncAck = true
                                        st.ackValue = u(p[1])
                                    }
                                }
                            }
                        }
                    } else {
                        Thread.sleep(40)
                    }
                }
            }

            // Los Buds suelen enviar su estado al conectar; si no, lo provocamos con MANAGER_INFO.
            pump(1800) { st.gotExt }
            send(Protocol.ID_MANAGER_INFO, byteArrayOf(1, 1, Build.VERSION.SDK_INT.toByte()))
            if (!st.gotExt) pump(2500) { st.gotExt }

            if (want != null) {
                if (st.placement >= 0) {
                    // Nibble alto = izquierdo, bajo = derecho. 3 = en la caja, 4 = caja cerrada.
                    val pl = st.placement shr 4
                    val pr = st.placement and 0x0F
                    log.append("colocación L=").append(pl).append(" R=").append(pr).append('\n')
                    if ((pl == 3 || pl == 4) && (pr == 3 || pr == 4)) {
                        return "Buds en la caja"
                    }
                }
                st.gotExt = false
                st.ncSeen = false
                st.ncAck = false
                send(Protocol.ID_NC, byteArrayOf(want.toByte()))
                pump(2500) { st.ncSeen || st.gotExt || st.ncAck }
                if (!st.ncSeen && !st.gotExt && !st.ncAck) return "Sin confirmación del cambio"
                // Si piden aislamiento y no están los dos puestos, los Buds lo rechazan
                // (ajuste "Controles de ruido con un auricular" desactivado).
                val refusal = if ((want == Protocol.MODE_ANC || want == Protocol.MODE_ADAPTIVE) && st.placement >= 0 &&
                    ((st.placement shr 4) != 1 || (st.placement and 0x0F) != 1)
                ) "Ponte los dos Buds" else "Los Buds no aceptaron el cambio"
                if (st.ncAck && !st.ncSeen && !st.gotExt) {
                    log.append("ack valor=").append(st.ackValue).append('\n')
                    // El valor del ack es el modo en el que quedan los Buds.
                    if (st.ackValue in 0..3) {
                        st.mode = st.ackValue
                        if (st.mode != want) return refusal
                    } else {
                        st.needVerify = true
                    }
                } else if (st.mode != want) {
                    return refusal
                }
            } else if (!st.gotStatus) {
                return "Los Buds no enviaron estado"
            }
            return ""
        } finally {
            try {
                socket.close()
            } catch (e: Exception) {
                // nada que hacer
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun candidates(ctx: Context, a: BluetoothAdapter): List<BluetoothDevice> {
        val bonded: List<BluetoothDevice> = a.bondedDevices?.toList() ?: return emptyList()
        val prefs = Store.prefs(ctx)
        val out = ArrayList<BluetoothDevice>()

        fun add(d: BluetoothDevice?) {
            if (d != null && out.none { it.address == d.address }) out.add(d)
        }

        // 1) el último que funcionó, 2) el elegido a mano, 3) los que se llaman Buds3 Pro
        val good = prefs.getString("good", null)
        val saved = prefs.getString("addr", null)
        if (good != null) add(bonded.firstOrNull { it.address == good })
        if (saved != null) add(bonded.firstOrNull { it.address == saved })
        for (d in bonded) {
            if ((d.name ?: "").replace(" ", "").contains("Buds3Pro", true)) add(d)
        }
        if (out.isEmpty()) {
            for (d in bonded) {
                if (d.uuids?.any { it.uuid == Protocol.SPP_UUID } == true) add(d)
            }
        }
        return out.take(3)
    }

    /** Direcciones de los dispositivos de audio (A2DP) conectados ahora; null si no se pudo saber. */
    @SuppressLint("MissingPermission")
    private fun connectedAddresses(ctx: Context, a: BluetoothAdapter): Set<String>? {
        val latch = CountDownLatch(1)
        var result: Set<String>? = null
        var proxy: BluetoothProfile? = null
        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, p: BluetoothProfile) {
                proxy = p
                result = p.connectedDevices.map { it.address }.toSet()
                latch.countDown()
            }

            override fun onServiceDisconnected(profile: Int) {
            }
        }
        if (!a.getProfileProxy(ctx, listener, BluetoothProfile.A2DP)) return null
        latch.await(1500, TimeUnit.MILLISECONDS)
        val r = result
        val pr = proxy
        if (pr != null) {
            try {
                a.closeProfileProxy(BluetoothProfile.A2DP, pr)
            } catch (e: Exception) {
                // nada que hacer
            }
        }
        return r
    }

    @SuppressLint("MissingPermission")
    private fun openSocket(dev: BluetoothDevice, log: StringBuilder, timeoutMs: Long, insecure: Boolean): BluetoothSocket? {
        val s = if (insecure) dev.createInsecureRfcommSocketToServiceRecord(Protocol.SPP_UUID)
        else dev.createRfcommSocketToServiceRecord(Protocol.SPP_UUID)
        var failure: Exception? = null
        val t = Thread {
            try {
                s.connect()
            } catch (e: Exception) {
                failure = e
            }
        }
        t.start()
        t.join(timeoutMs)
        if (s.isConnected) return s
        val f = failure
        if (f != null) log.append("connect error: ").append(f.toString()).append('\n')
        else log.append("connect timeout\n")
        try {
            s.close()
        } catch (e: Exception) {
            // nada que hacer
        }
        return null
    }
}
