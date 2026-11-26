package sample;

import ytloom.api.Option;
import ytloom.api.Patch;

@Patch(name = "ResourcesPatch", description = "Adds a greeting and renames the General settings category")
final class ResourcesPatch {
	@Option(title = "General title", description = "Title of the General category in YouTube's settings")
	static String generalTitle = "Loom's General";
}
