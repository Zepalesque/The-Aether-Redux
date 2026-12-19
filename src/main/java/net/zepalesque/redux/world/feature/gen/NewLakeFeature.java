package net.zepalesque.redux.world.feature.gen;

import com.aetherteam.aether.AetherTags;
import com.aetherteam.aether.block.AetherBlocks;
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
import net.minecraft.world.level.levelgen.feature.stateproviders.RuleBasedBlockStateProvider;
import net.minecraft.world.level.material.Fluids;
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

		var lakePos = new LakePos(origin, originDepth);
		var lakeBlocks = getLakeBlocks(lakePos, noise, 48);
		var shoreBlocks = getLakeBlocks(lakePos, noise, 64);
		shoreBlocks.removeAll(lakeBlocks);

		lakeBlocks.forEach(b -> this.placeWater(ctx, b));
		shoreBlocks.forEach(b -> this.placeShore(ctx, b));

		return true;
	}

	private final HashSet<LakePos> getLakeBlocks(
		LakePos origin,
		DensityFunction noise,
		int decayDist
	) {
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
					var dist = (double)newPos.distManhattan(origin.pos) / decayDist;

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

	private void placeWater(FeaturePlaceContext<Config> context, LakePos lakePos) {
		var level = context.level();
		var pos = lakePos.pos();
		
		for (int depth = lakePos.depth(); depth > 0; --depth) {
			var currentPos = pos.below(depth - 1);

			if (!level.getBlockState(currentPos).canBeReplaced()) {
				this.placeFloor(context, currentPos);
				continue;
			}

			this.setBlock(
				level,
				currentPos,
				context.config().fluid().getState(context.random(), currentPos)
			);

			// Ensure there is lake floor below the water
			if (depth == lakePos.depth()) this.setBlock(level, currentPos.below(), AetherBlocks.AETHER_DIRT.get().defaultBlockState());
			this.placeFloor(context, currentPos.below());
		}

		// Ensure that exposed water flows
		level.scheduleTick(pos, Fluids.WATER, 0);
	}

	private void placeFloor(FeaturePlaceContext<Config> context, BlockPos pos) {
		var level = context.level();
		var floor = context.config().floor();
		var rand = context.random();

		if (level.getBlockState(pos).is(AetherTags.Blocks.AETHER_DIRT)) {
			this.setBlock(level, pos, floor.getState(level, rand, pos));
		}
	}

	private void placeShore(FeaturePlaceContext<Config> context, LakePos lakePos) {
		var level = context.level();
		var shore = context.config().shore();
		var pos = lakePos.pos();

		if (!level.getBlockState(pos).canBeReplaced()) return;
		this.setBlock(level, pos, shore.getState(level, context.random(), pos));
	}

	private final double calc(DensityFunction noise, BlockPos pos) {
		return noise.compute(new DensityFunction.SinglePointContext(pos.getX(), pos.getY(), pos.getZ()));
	}

	public static record Config(
		BlockStateProvider fluid,
		RuleBasedBlockStateProvider floor,
		RuleBasedBlockStateProvider shore,
		DensityFunction lakeNoise
	) implements FeatureConfiguration {
		public static final Codec<Config> CODEC = RecordCodecBuilder.create(
			builder -> builder.group(
				BlockStateProvider.CODEC.fieldOf("fluid").forGetter(Config::fluid),
				RuleBasedBlockStateProvider.CODEC.fieldOf("floor").forGetter(Config::floor),
				RuleBasedBlockStateProvider.CODEC.fieldOf("shore").forGetter(Config::shore),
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

		@Override
		public final boolean equals(Object other) {
			return other instanceof LakePos lakePos ? lakePos.pos.equals(this.pos) : false;
		}
	}
}
