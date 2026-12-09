package de.raindancer118.streamkit.core;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Turns any object, typically a packet, into one readable line: records and plain classes by their fields, the rest
 * by their own toString. Bounded in depth, list length and total size, so a recording never chokes on one packet.
 */
public final class Describe {
	private static final int DEPTH = 4;
	private static final int ITEMS = 64;
	private static final int MAX = 4000;

	private Describe() {
	}

	/** {@code special} formats types this class cannot know (items, chat components); null means "not mine". */
	public static String of(Object o, Function<Object, String> special) {
		StringBuilder out = new StringBuilder();
		new Describe.Walk(special, out).add(o, DEPTH);
		return out.length() > MAX ? out.substring(0, MAX) + "…" : out.toString();
	}

	private record Walk(Function<Object, String> special, StringBuilder out, Set<Object> seen) {
		Walk(Function<Object, String> special, StringBuilder out) {
			this(special, out, java.util.Collections.newSetFromMap(new IdentityHashMap<>()));
		}

		void add(Object o, int depth) {
			if (out.length() > MAX) {
				return;
			}
			if (o == null) {
				out.append("null");
				return;
			}
			String own = special.apply(o);
			if (own != null) {
				out.append(own);
				return;
			}
			if (o instanceof CharSequence || o instanceof Number || o instanceof Boolean || o instanceof Character
					|| o instanceof Enum<?> || o instanceof java.util.UUID) {
				out.append(o);
				return;
			}
			if (o instanceof Optional<?> opt) {
				add(opt.orElse(null), depth);
				return;
			}
			if (depth == 0 || !seen.add(o)) {
				out.append(o.getClass().getSimpleName()).append('…');
				return;
			}
			if (o instanceof byte[] bytes) {
				out.append('<').append(bytes.length).append(" bytes>");
			} else if (o.getClass().isArray()) {
				List<Object> items = new ArrayList<>();
				for (int i = 0; i < Array.getLength(o); i++) {
					items.add(Array.get(o, i));
				}
				list(items, depth);
			} else if (o instanceof Collection<?> c) {
				list(c, depth);
			} else if (o instanceof Map<?, ?> m) {
				out.append('{');
				int i = 0;
				for (Map.Entry<?, ?> e : m.entrySet()) {
					if (i++ > 0) {
						out.append(", ");
					}
					add(e.getKey(), depth - 1);
					out.append('=');
					add(e.getValue(), depth - 1);
				}
				out.append('}');
			} else if (o.getClass().isRecord()) {
				fields(o, depth, recordFields(o.getClass()));
			} else if (hasOwnToString(o.getClass())) {
				out.append(o);
			} else {
				fields(o, depth, plainFields(o.getClass()));
			}
		}

		private void list(Collection<?> items, int depth) {
			out.append('[');
			int i = 0;
			for (Object item : items) {
				if (i == ITEMS) {
					out.append("…+").append(items.size() - ITEMS);
					break;
				}
				if (i++ > 0) {
					out.append(", ");
				}
				add(item, depth - 1);
			}
			out.append(']');
		}

		private void fields(Object o, int depth, List<Field> fields) {
			out.append(o.getClass().getSimpleName()).append('{');
			int i = 0;
			for (Field f : fields) {
				Object value;
				try {
					f.setAccessible(true);
					value = f.get(o);
				} catch (ReflectiveOperationException | RuntimeException e) {
					continue;
				}
				if (i++ > 0) {
					out.append(", ");
				}
				out.append(f.getName()).append('=');
				add(value, depth - 1);
			}
			out.append('}');
		}
	}

	private static List<Field> recordFields(Class<?> type) {
		List<Field> fields = new ArrayList<>();
		for (RecordComponent c : type.getRecordComponents()) {
			try {
				fields.add(type.getDeclaredField(c.getName()));
			} catch (NoSuchFieldException ignored) {
				// every component has its field
			}
		}
		return fields;
	}

	private static List<Field> plainFields(Class<?> type) {
		List<Field> fields = new ArrayList<>();
		List<Class<?>> chain = new ArrayList<>();
		for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
			chain.addFirst(c);
		}
		for (Class<?> c : chain) {
			for (Field f : c.getDeclaredFields()) {
				if (!Modifier.isStatic(f.getModifiers()) && !f.isSynthetic()) {
					fields.add(f);
				}
			}
		}
		return fields;
	}

	private static boolean hasOwnToString(Class<?> type) {
		try {
			return type.getMethod("toString").getDeclaringClass() != Object.class;
		} catch (NoSuchMethodException e) {
			return false;
		}
	}
}
