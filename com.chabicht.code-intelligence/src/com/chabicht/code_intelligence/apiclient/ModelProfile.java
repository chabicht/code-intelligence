package com.chabicht.code_intelligence.apiclient;

import java.util.List;

import com.chabicht.code_intelligence.chat.ChatSettings.ReasoningControlMode;
import com.chabicht.code_intelligence.chat.ChatSettings.ReasoningEffort;

/** Effective settings for one deployment. Null token counts mean unknown capacity. */
public record ModelProfile(ReasoningControlMode mode, List<ReasoningEffort> efforts,
		boolean temperature, boolean topP, boolean topK,
		boolean autoOutputLimit, boolean emitStrictToolFlag, Integer contextWindow, Integer input, Integer output,
		CompactionSettings compaction) {

	public ModelProfile {
		efforts = List.copyOf(efforts);
	}

	public ReasoningEffort normalize(ReasoningEffort effort) {
		return effort != null && efforts.contains(effort) ? effort : ReasoningEffort.DEFAULT;
	}
}
