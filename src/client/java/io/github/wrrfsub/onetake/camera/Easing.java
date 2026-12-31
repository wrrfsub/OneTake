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

	abstract double apply(double t);
}
