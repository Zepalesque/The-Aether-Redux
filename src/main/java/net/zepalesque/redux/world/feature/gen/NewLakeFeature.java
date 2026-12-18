package net.zepalesque.redux.world.feature.gen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;
import net.zepalesque.zenith.api.world.density.PerlinNoiseFunction;

public class NewLakeFeature extends Feature<NewLakeFeature.Config> {
	private final int DEPTH = 7;
	
	public NewLakeFeature(Codec<Config> codec) {
		super(codec);
	}

	@Override
	public boolean place(FeaturePlaceContext<Config> ctx) {
		var origin = ctx.origin();
		var cfg = ctx.config();
		var lvl = ctx.level();

		var noise = cfg.lakeNoise();
		var visitor = PerlinNoiseFunction.createOrGetVisitor(lvl.getSeed() + 1);
		noise.mapAll(visitor);

		var originDepth = (int)(calc(noise, origin) * DEPTH);
		if (originDepth < 2) return false;

		var lakeBlocks = getLakeBlocks(new LakePos(origin, originDepth), noise);
		var fluid = cfg.fluid();
		var rand = ctx.random();

		for (var block : lakeBlocks) {
			for (int depth = block.depth(); depth > 0; --depth) {
				var pos = block.pos().relative(Direction.DOWN, depth);
				var state = fluid.getState(rand, pos);
				this.setBlock(lvl, pos, state);
			}
		}

		return true;
	}

	private final HashSet<LakePos> getLakeBlocks(LakePos origin, DensityFunction noise) {
		var lakeBlocks = new HashSet<LakePos>(64);
		var oldEdgeBlocks = new HashSet<LakePos>(64);
		var newEdgeBlocks = new HashSet<LakePos>(64);
		newEdgeBlocks.add(origin);

		while (!newEdgeBlocks.isEmpty()) {
			lakeBlocks.addAll(oldEdgeBlocks);
			oldEdgeBlocks.clear();
			oldEdgeBlocks.addAll(newEdgeBlocks);
			newEdgeBlocks.clear();

			for (var block : oldEdgeBlocks) {
				for (var dir : Direction.Plane.HORIZONTAL) {
					var newPos = block.pos.relative(dir);
					var dist = (double)newPos.distManhattan(origin.pos) / 48;

					var newDepth = (int)Math.round((calc(noise, newPos) - dist) * DEPTH);

					if (newDepth > block.depth) newDepth = block.depth;

					var lakePos = new LakePos(newPos, newDepth);

					if (
						newDepth <= 0
						|| oldEdgeBlocks.contains(lakePos)
						|| newEdgeBlocks.contains(lakePos)
						|| lakeBlocks.contains(lakePos)
					) continue;

					newEdgeBlocks.add(new LakePos(newPos, newDepth));
				}
			}
		}
		
		lakeBlocks.addAll(oldEdgeBlocks);
		return lakeBlocks;
	}

	private final double calc(DensityFunction noise, BlockPos pos) {
		return noise.compute(new DensityFunction.SinglePointContext(pos.getX(), pos.getY(), pos.getZ()));
	}

	public static record Config(
		BlockStateProvider fluid,
		DensityFunction lakeNoise
	) implements FeatureConfiguration {
		public static final Codec<Config> CODEC = RecordCodecBuilder.create(
			builder -> builder.group(
				BlockStateProvider.CODEC.fieldOf("fluid").forGetter(Config::fluid),
				DensityFunction.HOLDER_HELPER_CODEC.fieldOf("lake_noise").forGetter(Config::lakeNoise)
			).apply(builder, Config::new)
		);
	}

	// Ideally this'd be a value class
	final record LakePos(
		BlockPos pos,
		int depth
	) {
		@Override
		public final int hashCode() {
			return this.pos.hashCode();
		}
	}
}
