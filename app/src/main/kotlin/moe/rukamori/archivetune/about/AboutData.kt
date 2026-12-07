/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.about

import moe.rukamori.archivetune.BuildConfig
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.about.AboutContributor
import moe.rukamori.archivetune.about.AboutContributorCollection
import moe.rukamori.archivetune.about.AboutDependencyLicense
import moe.rukamori.archivetune.about.AboutDependencyLicenseCollection
import moe.rukamori.archivetune.about.AboutTranslationContributor
import moe.rukamori.archivetune.about.AboutTranslationContributorCollection
import moe.rukamori.archivetune.currentBuildHash

internal const val MaxDisplayedContributors = 20
internal const val ContributorsReadMoreUrl = "https://github.com/aswadhkrishna/OzonePlayer/graphs/contributors"
internal const val UpstreamContributorsReadMoreUrl = "https://github.com/MuwMx/YumaPlayer/graphs/contributors"

private val UpstreamOnlyContributorLogins = setOf(
    "muwmx",
    "snowind24",
    "diavyx",
    "netus1m",
    "anuj990",
    "3otxe",
    "gama-days",
    "corgi1978",
    "momenahmed05",
    "davex536",
    "aravindrejidev",
    "anmol-strs",
    "dimahash",
    "lucas4026b",
    "ggottes",
    "alaoguk160-commits",
    "mathinraj",
    "nogaemer",
)

private val BaseUpstreamContributors = listOf(
    AboutContributorUiModel(
        login = "MuwMx",
        avatarUrl = "https://avatars.githubusercontent.com/u/138480557?v=4",
        profileUrl = "https://github.com/MuwMx",
    ),
    AboutContributorUiModel(
        login = "Rukamori",
        avatarUrl = "https://github.com/rukamori.png",
        profileUrl = "https://github.com/rukamori",
    ),
    AboutContributorUiModel(
        login = "mostafaalagamy",
        avatarUrl = "https://avatars.githubusercontent.com/u/80542861?v=4",
        profileUrl = "https://github.com/mostafaalagamy",
    ),
    AboutContributorUiModel(
        login = "z-huang",
        avatarUrl = "https://avatars.githubusercontent.com/u/110614797?v=4",
        profileUrl = "https://github.com/z-huang",
    ),
    AboutContributorUiModel(
        login = "mikooochi",
        avatarUrl = "https://avatars.githubusercontent.com/u/89002922?v=4",
        profileUrl = "https://github.com/mikooochi",
    ),
    AboutContributorUiModel(
        login = "shinonatsukii",
        avatarUrl = "https://avatars.githubusercontent.com/u/195509093?v=4",
        profileUrl = "https://github.com/shinonatsukii",
    ),
    AboutContributorUiModel(
        login = "Windowstechtips",
        avatarUrl = "https://avatars.githubusercontent.com/u/93458424?v=4",
        profileUrl = "https://github.com/Windowstechtips",
    ),
    AboutContributorUiModel(
        login = "4nx3b",
        avatarUrl = "https://avatars.githubusercontent.com/u/203143605?v=4",
        profileUrl = "https://github.com/4nx3b",
    ),
)

private val VerifiedCreditGroups = AboutCreditGroupCollection.of(
    AboutCreditGroup(
        titleResId = R.string.about_credits_group_based_on,
        items = AboutCreditCollection.of(
            AboutCreditItem(
                nameResId = R.string.about_credit_archivetune_name,
                authorResId = R.string.about_credit_archivetune_author,
                licenseResId = R.string.about_credit_license_gpl3,
                descriptionResId = null,
                urlResId = R.string.about_credit_archivetune_url,
            ),
            AboutCreditItem(
                nameResId = R.string.about_credit_yumaplayer_name,
                authorResId = R.string.about_credit_yumaplayer_author,
                licenseResId = R.string.about_credit_license_gpl3,
                descriptionResId = null,
                urlResId = R.string.about_credit_yumaplayer_url,
            ),
        ),
    ),
    AboutCreditGroup(
        titleResId = R.string.about_credits_group_ported,
        items = AboutCreditCollection.of(
            AboutCreditItem(
                nameResId = R.string.about_credit_stash_name,
                authorResId = R.string.about_credit_stash_author,
                licenseResId = R.string.about_credit_license_gpl3,
                descriptionResId = null,
                urlResId = R.string.about_credit_stash_url,
            ),
            AboutCreditItem(
                nameResId = R.string.about_credit_qbdlx_name,
                authorResId = R.string.about_credit_qbdlx_author,
                licenseResId = null,
                descriptionResId = null,
                urlResId = R.string.about_credit_qbdlx_url,
            ),
            AboutCreditItem(
                nameResId = R.string.about_credit_mochy_name,
                authorResId = R.string.about_credit_mochy_author,
                licenseResId = R.string.about_credit_license_gpl3,
                descriptionResId = null,
                urlResId = R.string.about_credit_mochy_url,
            ),
            AboutCreditItem(
                nameResId = R.string.about_credit_orchard_name,
                authorResId = R.string.about_credit_orchard_author,
                licenseResId = R.string.about_credit_license_agpl3,
                descriptionResId = null,
                urlResId = R.string.about_credit_orchard_url,
            ),
            AboutCreditItem(
                nameResId = R.string.about_credit_morphe_name,
                authorResId = R.string.about_credit_morphe_author,
                licenseResId = R.string.about_credit_license_gpl3,
                descriptionResId = null,
                urlResId = R.string.about_credit_morphe_url,
            ),
            AboutCreditItem(
                nameResId = R.string.about_credit_innertube_name,
                authorResId = R.string.about_credit_innertube_author,
                licenseResId = R.string.about_credit_license_gpl3,
                descriptionResId = null,
                urlResId = R.string.about_credit_innertube_url,
            ),
            AboutCreditItem(
                nameResId = R.string.about_credit_metrolist_name,
                authorResId = R.string.about_credit_metrolist_author,
                licenseResId = R.string.about_credit_license_gpl3,
                descriptionResId = null,
                urlResId = R.string.about_credit_metrolist_url,
            ),
            AboutCreditItem(
                nameResId = R.string.about_credit_simpmusic_name,
                authorResId = R.string.about_credit_simpmusic_author,
                licenseResId = R.string.about_credit_license_gpl3,
                descriptionResId = null,
                urlResId = R.string.about_credit_simpmusic_url,
            ),
            AboutCreditItem(
                nameResId = R.string.about_credit_newpipe_name,
                authorResId = R.string.about_credit_newpipe_author,
                licenseResId = R.string.about_credit_license_gpl3,
                descriptionResId = null,
                urlResId = R.string.about_credit_newpipe_url,
            ),
        ),
    ),
    AboutCreditGroup(
        titleResId = R.string.about_credits_group_inspiration,
        items = AboutCreditCollection.of(
            AboutCreditItem(
                nameResId = R.string.about_credit_meld_name,
                authorResId = R.string.about_credit_meld_author,
                licenseResId = R.string.about_credit_license_gpl3,
                descriptionResId = R.string.about_credit_meld_desc,
                urlResId = R.string.about_credit_meld_url,
            ),
            AboutCreditItem(
                nameResId = R.string.about_credit_pixelplayer_name,
                authorResId = R.string.about_credit_pixelplayer_author,
                licenseResId = null,
                descriptionResId = R.string.about_credit_pixelplayer_desc,
                urlResId = R.string.about_credit_pixelplayer_url,
            ),
        ),
    ),
    AboutCreditGroup(
        titleResId = R.string.about_credits_group_services,
        items = AboutCreditCollection.of(
            AboutCreditItem(
                nameResId = R.string.about_credit_lrclib_name,
                authorResId = R.string.about_credit_lrclib_author,
                licenseResId = null,
                descriptionResId = null,
                urlResId = R.string.about_credit_lrclib_url,
            ),
            AboutCreditItem(
                nameResId = R.string.about_credit_betterlyrics_name,
                authorResId = R.string.about_credit_betterlyrics_author,
                licenseResId = null,
                descriptionResId = null,
                urlResId = R.string.about_credit_betterlyrics_url,
            ),
            AboutCreditItem(
                nameResId = R.string.about_credit_youlyplus_name,
                authorResId = R.string.about_credit_youlyplus_author,
                licenseResId = null,
                descriptionResId = null,
                urlResId = R.string.about_credit_youlyplus_url,
            ),
            AboutCreditItem(
                nameResId = R.string.about_credit_unison_name,
                authorResId = R.string.about_credit_unison_author,
                licenseResId = null,
                descriptionResId = null,
                urlResId = R.string.about_credit_unison_url,
            ),
            AboutCreditItem(
                nameResId = R.string.about_credit_kugou_name,
                authorResId = R.string.about_credit_kugou_author,
                licenseResId = null,
                descriptionResId = null,
                urlResId = R.string.about_credit_kugou_url,
            ),
            AboutCreditItem(
                nameResId = R.string.about_credit_sponsorblock_name,
                authorResId = R.string.about_credit_sponsorblock_author,
                licenseResId = R.string.about_credit_license_gpl3,
                descriptionResId = null,
                urlResId = R.string.about_credit_sponsorblock_url,
            ),
            AboutCreditItem(
                nameResId = R.string.about_credit_ryd_name,
                authorResId = R.string.about_credit_ryd_author,
                licenseResId = R.string.about_credit_license_gpl3,
                descriptionResId = null,
                urlResId = R.string.about_credit_ryd_url,
            ),
        ),
    ),
)

private fun splitOzoneContributorsState(
    contributorsState: AboutContributorsUiState,
): Pair<AboutContributorsUiState, AboutContributorUiCollection> {
    if (contributorsState !is AboutContributorsUiState.Success) {
        return contributorsState to AboutContributorUiCollection.from(BaseUpstreamContributors)
    }

    val ozoneList = ArrayList<AboutContributorUiModel>()
    val upstreamList = ArrayList<AboutContributorUiModel>(BaseUpstreamContributors.size + contributorsState.contributors.size)
    val seenUpstream = HashSet<String>()

    BaseUpstreamContributors.forEach { member ->
        if (seenUpstream.add(member.login.lowercase())) {
            upstreamList.add(member)
        }
    }

    contributorsState.contributors.forEach { contributor ->
        val normalizedLogin = contributor.login.lowercase()
        if (normalizedLogin in UpstreamOnlyContributorLogins) {
            if (seenUpstream.add(normalizedLogin)) {
                upstreamList.add(contributor)
            }
        } else {
            ozoneList.add(contributor)
        }
    }

    val ozoneState = AboutContributorsUiState.Success(AboutContributorUiCollection.from(ozoneList))
    return ozoneState to AboutContributorUiCollection.from(upstreamList)
}

internal fun buildAboutUiModel(
    contributorsState: AboutContributorsUiState,
    dependencyLicensesState: AboutDependencyLicensesUiState,
    translationContributorsState: AboutTranslationContributorsUiState,
    isOverflowMenuExpanded: Boolean,
    activeDialog: AboutDialog,
): AboutUiModel {
    val (ozoneContributorsState, upstreamContributors) = splitOzoneContributorsState(contributorsState)
    return AboutUiModel(
        appNameResId = R.string.ui_app_name,
        versionName = BuildConfig.VERSION_NAME,
        buildHash = currentBuildHash,
        buildVariant = if (BuildConfig.DEBUG) "DEBUG" else BuildConfig.ARCHITECTURE.uppercase(),
        primaryLinks = AboutLinkCollection.of(
            AboutLinkUiModel(
                id = "github",
                iconResId = R.drawable.ic_github,
                labelResId = R.string.about_content_desc_github,
                url = "https://github.com/aswadhkrishna/OzonePlayer",
            ),
        ),
        leadDeveloper = TeamMember(
            avatarUrl = "https://github.com/aswadhkrishna.png",
            name = "Aswadh Krishna",
            positionResId = R.string.about_position_lead_dev,
            profileUrl = "https://github.com/aswadhkrishna",
            links = AboutLinkCollection.of(
                AboutLinkUiModel(
                    id = "github",
                    iconResId = R.drawable.ic_github,
                    labelResId = R.string.about_content_desc_github,
                    url = "https://github.com/aswadhkrishna",
                ),
            ),
        ),
        collaborators = TeamMemberCollection.Empty,
        respecters = TeamMemberCollection.Empty,
        contributorsState = ozoneContributorsState,
        contributorsReadMoreUrl = ContributorsReadMoreUrl,
        upstreamContributors = upstreamContributors,
        upstreamContributorsReadMoreUrl = UpstreamContributorsReadMoreUrl,
        creditGroups = VerifiedCreditGroups,
        dependencyLicensesState = dependencyLicensesState,
        translationContributorsState = translationContributorsState,
        isOverflowMenuExpanded = isOverflowMenuExpanded,
        activeDialog = activeDialog,
    )
}

internal fun AboutContributorCollection.toUiCollection(): AboutContributorUiCollection {
    val contributors = ArrayList<AboutContributorUiModel>(MaxDisplayedContributors)
    forEach { contributor ->
        contributors.add(contributor.toUiModel())
    }
    return AboutContributorUiCollection.from(contributors)
}

internal fun AboutContributor.toUiModel(): AboutContributorUiModel =
    AboutContributorUiModel(
        login = login,
        avatarUrl = avatarUrl,
        profileUrl = profileUrl,
    )

internal fun AboutTranslationContributorCollection.toUiCollection(): AboutTranslationContributorUiCollection {
    val contributors = ArrayList<AboutTranslationContributorUiModel>(size)
    for (index in 0 until size) {
        contributors.add(this[index].toUiModel())
    }
    return AboutTranslationContributorUiCollection.from(contributors)
}

internal fun AboutTranslationContributor.toUiModel(): AboutTranslationContributorUiModel =
    AboutTranslationContributorUiModel(
        language = language,
        contributors = contributors.joinToString().takeIf(String::isNotBlank),
    )

internal fun AboutDependencyLicenseCollection.toUiCollection(): AboutDependencyLicenseUiCollection {
    val licenses = ArrayList<AboutDependencyLicenseUiModel>(size)
    for (index in 0 until size) {
        licenses.add(this[index].toUiModel())
    }
    return AboutDependencyLicenseUiCollection.from(licenses)
}

internal fun AboutDependencyLicense.toUiModel(): AboutDependencyLicenseUiModel =
    AboutDependencyLicenseUiModel(name = name, version = version, licenses = licenses)
