package com.dsp2.genshinerc.common.world.entity.combat;

import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieAttackAPI;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import yesman.epicfight.api.animation.Animator;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.utils.math.MathUtils;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.world.capabilities.entitypatch.Faction;
import yesman.epicfight.world.capabilities.entitypatch.MobPatch;
import yesman.epicfight.world.damagesource.StunType;

public abstract class CombatAvatar<T extends Mob> extends MobPatch<T> {
    protected AssetAccessor<? extends StaticAnimation> burstMotion;
    protected AssetAccessor<? extends StaticAnimation> staggerMotion;
    private boolean burstReady;
    private boolean burstLocked;
    private boolean orbitLocked;
    private final FightContext context = new FightContext();
    private TacticMachine machine;

    public CombatAvatar(Faction faction) {
        super(faction);
    }

    protected abstract TacticGraph defineTactics();

    protected abstract String entryTactic();

    public TacticMachine tactics() {
        if (machine == null) {
            machine = new TacticMachine(defineTactics());
            machine.enter(entryTactic());
        }
        return machine;
    }

    protected FightContext context() {
        return context;
    }

    protected final void registerZhenMieMove(AttackAnimation animation, ZhenMieAttackAPI.Profile profile) {
        ZhenMieAttackAPI.registerAnimation(getOriginal().getType(), animation, profile);
    }

    protected final void registerZhenMieMove(AttackAnimation animation, int phase, ZhenMieAttackAPI.Profile profile) {
        ZhenMieAttackAPI.registerPhase(getOriginal().getType(), animation, phase, profile);
    }

    protected void advanceTactic(LivingEntity target) {
        if (isLogicalClient()) return;
        TacticMachine tactics = tactics();
        T original = getOriginal();
        if (!tactics.active()) return;

        context.gap = target == null ? Float.POSITIVE_INFINITY : original.distanceTo(target);
        context.targetLiving = target != null && target.isAlive();
        context.targetGrounded = context.targetLiving && target.onGround();
        context.vitality = original.getHealth() / Math.max(1f, original.getMaxHealth());
        context.diceRoll = original.getRandom().nextInt(100);
        tactics.update(this, context);
    }

    @Override
    public void onJoinWorld(T original, EntityJoinLevelEvent event) {
        super.onJoinWorld(original, event);
    }

    @Override
    public void initAnimator(Animator animator) {
        super.initAnimator(animator);
    }

    @Override
    public void updateMotion(boolean considerInaction) {}

    @Override
    public AssetAccessor<? extends StaticAnimation> getHitAnimation(StunType type) {
        return switch (type) {
            case SHORT, HOLD, LONG, KNOCKDOWN, NEUTRALIZE -> staggerMotion;
            default -> null;
        };
    }

    @Override
    public OpenMatrix4f getModelMatrix(float partialTicks) {
        T original = getOriginal();
        float previousYaw = isLogicalClient() ? original.yBodyRotO : original.yBodyRot;
        return MathUtils.getModelMatrixIntegral(0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F,
                previousYaw, original.yBodyRot, partialTicks, 1F, 1F, 1F);
    }

    public AssetAccessor<? extends StaticAnimation> staggerMotion() { return staggerMotion; }
    public AssetAccessor<? extends StaticAnimation> burstMotion() { return burstMotion; }
    public boolean burstReady() { return burstReady; }
    public void setBurstReady(boolean value) { burstReady = value; }
    public boolean burstLocked() { return burstLocked; }
    public void lockBurst() { burstLocked = true; }
    public boolean orbitLocked() { return orbitLocked; }
    public void lockOrbit() { orbitLocked = true; }

    public AssetAccessor<? extends StaticAnimation> activeMotion() {
        return isLogicalClient() ? getClientAnimator().baseLayer.animationPlayer.getRealAnimation()
                : getServerAnimator().animationPlayer.getRealAnimation();
    }

    public float motionClock() {
        return isLogicalClient() ? getClientAnimator().baseLayer.animationPlayer.getPrevElapsedTime()
                : getServerAnimator().animationPlayer.getElapsedTime();
    }
}
