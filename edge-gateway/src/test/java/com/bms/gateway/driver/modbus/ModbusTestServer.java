package com.bms.gateway.driver.modbus;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 测试用 Modbus TCP 从站：FC1/2/3/4/5/6/16，寄存器与线圈地址空间独立。
 */
final class ModbusTestServer implements AutoCloseable {

    private final ServerSocket serverSocket;

    private final int[] holding = new int[20_000];

    private final int[] input = new int[20_000];

    private final boolean[] coils = new boolean[20_000];

    private final boolean[] discrete = new boolean[20_000];

    private final AtomicInteger requests = new AtomicInteger();

    private final Thread thread;

    private volatile Socket client;

    private volatile boolean running = true;

    ModbusTestServer() throws IOException {
        serverSocket = new ServerSocket(0);
        thread = new Thread(this::serve, "modbus-test-server");
        thread.setDaemon(true);
        thread.start();
    }

    int port() {
        return serverSocket.getLocalPort();
    }

    int requests() {
        return requests.get();
    }

    void setHolding(int address, int... values) {
        System.arraycopy(values, 0, holding, address, values.length);
    }

    int holding(int address) {
        return holding[address];
    }

    void setCoil(int address, boolean value) {
        coils[address] = value;
    }

    boolean coil(int address) {
        return coils[address];
    }

    void setDiscrete(int address, boolean value) {
        discrete[address] = value;
    }

    private void serve() {
        try (ServerSocket server = serverSocket) {
            while (running) {
                try (Socket socket = server.accept()) {
                    client = socket;
                    handle(socket);
                } catch (IOException ex) {
                    if (running) {
                        continue;
                    }
                } finally {
                    client = null;
                }
            }
        } catch (IOException ignored) {
            // 关闭时退出
        }
    }

    private void handle(Socket socket) throws IOException {
        InputStream inputStream = socket.getInputStream();
        OutputStream outputStream = socket.getOutputStream();
        while (running) {
            byte[] header = readFully(inputStream, 7);
            int transaction = ((header[0] & 0xFF) << 8) | (header[1] & 0xFF);
            int length = ((header[4] & 0xFF) << 8) | (header[5] & 0xFF);
            int unit = header[6];
            byte[] pdu = readFully(inputStream, length - 1);
            requests.incrementAndGet();
            byte[] response = handlePdu(pdu);
            outputStream.write(frame(transaction, unit, response));
            outputStream.flush();
        }
    }

    private byte[] handlePdu(byte[] pdu) {
        int function = pdu[0] & 0xFF;
        int address = u16(pdu, 1);
        int quantity = u16(pdu, 3);
        return switch (function) {
            case 1 -> bits(function, coils, address, quantity);
            case 2 -> bits(function, discrete, address, quantity);
            case 3 -> registers(function, holding, address, quantity);
            case 4 -> registers(function, input, address, quantity);
            case 5 -> {
                coils[address] = quantity == 0xFF00;
                yield pdu;
            }
            case 6 -> {
                holding[address] = quantity;
                yield pdu;
            }
            case 16 -> {
                int count = u16(pdu, 3);
                for (int index = 0; index < count; index++) {
                    holding[address + index] = u16(pdu, 6 + index * 2);
                }
                yield new byte[] {(byte) 16, pdu[1], pdu[2], pdu[3], pdu[4]};
            }
            default -> new byte[] {(byte) (function | 0x80), 0x01};
        };
    }

    private static byte[] bits(int function, boolean[] space, int address, int quantity) {
        int byteCount = (quantity + 7) / 8;
        byte[] response = new byte[2 + byteCount];
        response[0] = (byte) function;
        response[1] = (byte) byteCount;
        for (int index = 0; index < quantity; index++) {
            if (space[address + index]) {
                response[2 + index / 8] |= (byte) (1 << (index % 8));
            }
        }
        return response;
    }

    private static byte[] registers(int function, int[] space, int address, int quantity) {
        byte[] response = new byte[2 + quantity * 2];
        response[0] = (byte) function;
        response[1] = (byte) (quantity * 2);
        for (int index = 0; index < quantity; index++) {
            response[2 + index * 2] = (byte) (space[address + index] >> 8);
            response[3 + index * 2] = (byte) space[address + index];
        }
        return response;
    }

    private static byte[] frame(int transaction, int unit, byte[] pdu) {
        byte[] frame = new byte[7 + pdu.length];
        frame[0] = (byte) (transaction >> 8);
        frame[1] = (byte) transaction;
        int length = pdu.length + 1;
        frame[4] = (byte) (length >> 8);
        frame[5] = (byte) length;
        frame[6] = (byte) unit;
        System.arraycopy(pdu, 0, frame, 7, pdu.length);
        return frame;
    }

    private static byte[] readFully(InputStream input, int length) throws IOException {
        byte[] buffer = input.readNBytes(length);
        if (buffer.length < length) {
            throw new EOFException("连接已关闭");
        }
        return buffer;
    }

    private static int u16(byte[] bytes, int offset) {
        return ((bytes[offset] & 0xFF) << 8) | (bytes[offset + 1] & 0xFF);
    }

    @Override
    public void close() {
        running = false;
        Socket current = client;
        if (current != null) {
            try {
                current.close();
            } catch (IOException ignored) {
                // 关闭测试连接
            }
        }
        try {
            serverSocket.close();
        } catch (IOException ignored) {
            // 关闭测试服务
        }
        thread.interrupt();
    }
}
