package de.raindancer118.streamkit.zombies.map;

/** Whether a point is on screen: inside the camera's view, worked out from where it looks and the field of view. */
public final class Sight {
	private Sight() {
	}

	/**
	 * @param dx         offset of the point from the eye, x; likewise {@code dy} (up) and {@code dz}
	 * @param yaw        Minecraft yaw in degrees: 0 looks south (+z), 90 west
	 * @param pitch      Minecraft pitch in degrees, positive looking down
	 * @param verticalFov the vertical field of view in degrees
	 * @param aspect     screen width over height
	 */
	public static boolean inView(double dx, double dy, double dz, float yaw, float pitch, double verticalFov, double aspect) {
		double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
		double fx = -Math.sin(y) * Math.cos(p), fy = -Math.sin(p), fz = Math.cos(y) * Math.cos(p);
		double rx = -Math.cos(y), rz = -Math.sin(y);
		// up = right x forward
		double ux = -rz * fy, uy = rz * fx - rx * fz, uz = rx * fy;
		double forward = dx * fx + dy * fy + dz * fz;
		if (forward <= 0) {
			return false;
		}
		double half = Math.tan(Math.toRadians(verticalFov) / 2);
		return Math.abs(dx * rx + dz * rz) <= forward * half * aspect && Math.abs(dx * ux + dy * uy + dz * uz) <= forward * half;
	}
}
