package de.raindancer118.streamkit.core.obs;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A minimal RFC 6455 server that behaves like obs-websocket 5 for the replay buffer: Hello with an
 * auth challenge, checks Identify, answers requests and fires ReplayBufferSaved.
 */
final class FakeObs implements AutoCloseable {
	static final String SALT = "lM1GncleQOaCu9lT1yeUZhFYnqhsLLP1G5lAGo3ixaI=";
	static final String CHALLENGE = "+IxH4CnCiqpX1rM9scsNynZzbOe4KhDeYcTNS3PDaeY=";

	private final ServerSocket server = new ServerSocket(0);
	private final String password;
	final List<String> requestTypes = new CopyOnWriteArrayList<>();
	volatile boolean replayActive = true;
	volatile String receivedAuth;

	FakeObs(String password) throws IOException {
		this.password = password;
		Thread thread = new Thread(this::serve, "fake-obs");
		thread.setDaemon(true);
		thread.start();
	}

	int port() {
		return server.getLocalPort();
	}

	private void serve() {
		while (!server.isClosed()) {
			try (Socket socket = server.accept()) {
				session(socket);
			} catch (IOException | RuntimeException ignored) {
				// Next client.
			}
		}
	}

	private void session(Socket socket) throws IOException {
		InputStream in = socket.getInputStream();
		OutputStream out = socket.getOutputStream();
		String key = null;
		for (String line : readHeaders(in).split("\r\n")) {
			if (line.toLowerCase().startsWith("sec-websocket-key:")) {
				key = line.substring(line.indexOf(':') + 1).trim();
			}
		}
		String accept;
		try {
			accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1")
					.digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.UTF_8)));
		} catch (Exception e) {
			throw new IOException(e);
		}
		out.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
				+ "Sec-WebSocket-Accept: " + accept + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));

		send(out, "{\"op\":0,\"d\":{\"obsWebSocketVersion\":\"5.5.0\",\"rpcVersion\":1,"
				+ "\"authentication\":{\"challenge\":\"" + CHALLENGE + "\",\"salt\":\"" + SALT + "\"}}}");

		DataInputStream data = new DataInputStream(in);
		while (true) {
			String text = readFrame(data);
			if (text == null) {
				return;
			}
			JsonObject msg = JsonParser.parseString(text).getAsJsonObject();
			JsonObject d = msg.getAsJsonObject("d");
			int op = msg.get("op").getAsInt();
			if (op == 1) {
				receivedAuth = d.has("authentication") ? d.get("authentication").getAsString() : null;
				if (!ObsClient.authentication(password, SALT, CHALLENGE).equals(receivedAuth)) {
					close(out, 4009);
					return;
				}
				send(out, "{\"op\":2,\"d\":{\"negotiatedRpcVersion\":1}}");
			} else if (op == 6) {
				String type = d.get("requestType").getAsString();
				String id = d.get("requestId").getAsString();
				requestTypes.add(type);
				switch (type) {
					case "SaveReplayBuffer" -> {
						if (!replayActive) {
							respond(out, id, type, false, "{}", "Replay buffer is not active.");
						} else {
							respond(out, id, type, true, "{}", null);
							send(out, "{\"op\":5,\"d\":{\"eventType\":\"ReplayBufferSaved\",\"eventIntent\":64,"
									+ "\"eventData\":{\"savedReplayPath\":\"/videos/Replay 2026-12-09.mkv\"}}}");
						}
					}
					case "GetReplayBufferStatus" -> respond(out, id, type, true, "{\"outputActive\":" + replayActive + "}", null);
					case "StartReplayBuffer" -> {
						replayActive = true;
						respond(out, id, type, true, "{}", null);
					}
					default -> respond(out, id, type, false, "{}", "Unknown request");
				}
			}
		}
	}

	private static void respond(OutputStream out, String id, String type, boolean ok, String data, String comment) throws IOException {
		send(out, "{\"op\":7,\"d\":{\"requestType\":\"" + type + "\",\"requestId\":\"" + id + "\",\"requestStatus\":{\"result\":"
				+ ok + ",\"code\":" + (ok ? 100 : 501) + (comment == null ? "" : ",\"comment\":\"" + comment + "\"")
				+ "},\"responseData\":" + data + "}}");
	}

	private static String readHeaders(InputStream in) throws IOException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		int state = 0;
		while (state < 4) {
			int b = in.read();
			if (b < 0) {
				throw new IOException("closed");
			}
			bytes.write(b);
			state = (b == '\r' && (state == 0 || state == 2)) || (b == '\n' && (state == 1 || state == 3)) ? state + 1 : 0;
		}
		return bytes.toString(StandardCharsets.US_ASCII);
	}

	private static String readFrame(DataInputStream in) throws IOException {
		int b0 = in.read();
		if (b0 < 0) {
			return null;
		}
		int opcode = b0 & 0x0F;
		int b1 = in.readUnsignedByte();
		long len = b1 & 0x7F;
		if (len == 126) {
			len = in.readUnsignedShort();
		} else if (len == 127) {
			len = in.readLong();
		}
		byte[] mask = new byte[4];
		if ((b1 & 0x80) != 0) {
			in.readFully(mask);
		}
		byte[] payload = new byte[(int) len];
		in.readFully(payload);
		for (int i = 0; i < payload.length; i++) {
			payload[i] ^= mask[i % 4];
		}
		if (opcode == 8) {
			return null;
		}
		return new String(payload, StandardCharsets.UTF_8);
	}

	private static void send(OutputStream out, String text) throws IOException {
		byte[] payload = text.getBytes(StandardCharsets.UTF_8);
		out.write(0x81);
		if (payload.length < 126) {
			out.write(payload.length);
		} else {
			out.write(126);
			out.write(payload.length >> 8);
			out.write(payload.length & 0xFF);
		}
		out.write(payload);
		out.flush();
	}

	private static void close(OutputStream out, int code) throws IOException {
		out.write(0x88);
		out.write(2);
		out.write(code >> 8);
		out.write(code & 0xFF);
		out.flush();
	}

	@Override
	public void close() throws IOException {
		server.close();
	}
}
