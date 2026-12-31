package io.github.wrrfsub.onetake.camera;

public enum Easing {
	NONE {
		@Override
		double apply(double t) {
			return t;
		}
	},
	IN {
		@Override
		double apply(double t) {
			return t * t * (2 - t);
		}
	},
	OUT {
		@Override
		double apply(double t) {
			return 1 - IN.apply(1 - t);
		}
	},
	BOTH {
		@Override
		double apply(double t) {
			return t * t * (3 - 2 * t);
		}
	};

	private static final int PRECISION = 40;

	abstract double apply(double t);

	public boolean startsSoftly() {
		return this == IN || this == BOTH;
	}

	public boolean stopsSoftly() {
		return this == OUT || this == BOTH;
	}

	/** @return the t that {@link #apply} turns into the given value */
	double undo(double value) {
		double low = 0;
		double high = 1;

		for (int i = 0; i < PRECISION; i++) {
			double middle = (low + high) / 2;

			if (apply(middle) < value) {
				low = middle;
			} else {
				high = middle;
			}
		}

		return (low + high) / 2;
	}
}
