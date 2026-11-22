  def posters
    @posters ||= @topic.posts.where("post_number > 1").distinct.pluck(:user_id)
  end

  def update_user_stats
    # update posts count. NOTE that DirectoryItem.refresh will overwrite this by counting UserAction records.
    # update topics count
    UserStat.where(user_id: posters).update_all('post_count = post_count + 1')
    UserStat.where(user_id: @topic.user_id).update_all('topic_count = topic_count + 1')
  end

  def add_allowed_users
    # update posts count. NOTE that DirectoryItem.refresh will overwrite this by counting UserAction records.
    # update topics count
    UserStat.where(user_id: posters).update_all('post_count = post_count - 1')
    UserStat.where(user_id: @topic.user_id).update_all('topic_count = topic_count - 1')

    existing_allowed_users = @topic.topic_allowed_users.pluck(:user_id)
    users_to_allow = posters << @user.id

    if (users_to_allow | existing_allowed_users).length > SiteSetting.max_allowed_message_recipients
      users_to_allow = [@user.id]
    end

    (users_to_allow - existing_allowed_users).uniq.each do |user_id|
      @topic.topic_allowed_users.build(user_id: user_id)
    end

    @topic.save!
  end

